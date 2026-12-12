package eu.psapps.nyam.api

import android.content.Context
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** A refusal of the server: {@code code} is its error key (bad_credentials, forbidden…), or http_NNN. */
class ApiError(val status: Int, val code: String) : Exception(code)

/**
 * The nyam server's REST API with the session token as a Bearer (the server's TokenAuthenticationFilter). The token
 * lives in the app's private preferences; signing out removes it.
 */
class Api(context: Context, val server: String) {

    private val prefs = context.getSharedPreferences("session", Context.MODE_PRIVATE)
    val json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }

    var token: String?
        get() = prefs.getString("token", null)
        private set(value) {
            prefs.edit().apply { if (value == null) remove("token") else putString("token", value) }.apply()
        }

    private val http = HttpClient(OkHttp) {
        expectSuccess = false
        install(ContentNegotiation) { json(json) }
        install(HttpTimeout) {
            connectTimeoutMillis = 15_000
            requestTimeoutMillis = 120_000 // recognition of a photo takes a while
        }
    }

    private fun HttpRequestBuilder.auth() {
        token?.let { header(HttpHeaders.Authorization, "Bearer $it") }
    }

    private suspend fun check(r: HttpResponse): HttpResponse {
        if (r.status.isSuccess()) return r
        val code = runCatching {
            json.parseToJsonElement(r.bodyAsText()).jsonObject["error"]?.jsonPrimitive?.content
        }.getOrNull() ?: "http_${r.status.value}"
        if (r.status.value == 401) token = null
        throw ApiError(r.status.value, code)
    }

    private suspend inline fun <reified T> get(path: String, block: HttpRequestBuilder.() -> Unit = {}): T =
        check(http.get(server + path) { auth(); block() }).body()

    private suspend inline fun <reified T, reified B : Any> post(path: String, body: B): T =
        check(http.post(server + path) { auth(); contentType(ContentType.Application.Json); setBody(body) }).body()

    suspend fun login(login: String, password: String, device: String): Me {
        val s: Session = post("/api/auth/login", LoginRequest(login, password, device))
        token = s.token
        return s.user
    }

    suspend fun logout() {
        runCatching { check(http.post("$server/api/auth/logout") { auth() }) }
        token = null
    }

    suspend fun me(): Me = get("/api/auth/me")
    suspend fun profiles(): List<Profile> = get("/api/profiles")
    suspend fun day(profileId: String, day: String): DayView = get("/api/profiles/$profileId/days/$day")
    suspend fun mealSlots(profileId: String): List<MealSlot> = get("/api/profiles/$profileId/meal-slots")
    suspend fun addMeal(profileId: String, input: EntryInput): DayView = post("/api/profiles/$profileId/meals", input)

    suspend fun setGrams(entryId: String, itemId: String, grams: Double) {
        check(http.put("$server/api/meals/$entryId/items/$itemId") {
            auth(); contentType(ContentType.Application.Json); setBody(GramsInput(grams))
        })
    }

    suspend fun deleteItem(entryId: String, itemId: String) {
        check(http.delete("$server/api/meals/$entryId/items/$itemId") { auth() })
    }

    suspend fun water(profileId: String, day: String): WaterView = get("/api/profiles/$profileId/water/$day")
    suspend fun addWater(profileId: String, day: String, ml: Int): WaterView =
        post("/api/profiles/$profileId/water", WaterInput(day, ml))

    suspend fun removeWater(profileId: String, day: String): WaterView =
        check(http.delete("$server/api/profiles/$profileId/water/$day") { auth() }).body()

    suspend fun stats(profileId: String, days: Int): Stats =
        get("/api/profiles/$profileId/stats") { parameter("days", days) }

    suspend fun tips(profileId: String, day: String): List<Tip> =
        get("/api/profiles/$profileId/tips") { parameter("day", day) }
    suspend fun family(): List<FamilyMember> = get("/api/family/overview")
    suspend fun frequent(profileId: String, meal: String?): List<Frequent> =
        get("/api/profiles/$profileId/frequent") { meal?.let { parameter("meal", it) }; parameter("limit", 12) }

    suspend fun searchFoods(q: String): List<Food> = get("/api/foods") { parameter("q", q); parameter("limit", 20) }
    suspend fun aiStatus(): AiStatus = get("/api/ai/status")
    suspend fun barcode(code: String): BarcodeView = get("/api/foods/barcode/$code")
    suspend fun createFood(input: FoodInput): Food = post("/api/foods", input)

    /** Reads the nutrition table from a photo of a package; nothing is stored. */
    suspend fun readLabel(photo: ByteArray): LabelView = check(http.submitFormWithBinaryData(
        url = "$server/api/ai/label",
        formData = formData {
            append("photo", photo, Headers.build {
                append(HttpHeaders.ContentType, "image/jpeg")
                append(HttpHeaders.ContentDisposition, "filename=\"label.jpg\"")
            })
        },
    ) { auth() }).body()

    /** One turn of the recognition chat: new photos and/or words, with what was said and recognized before. */
    suspend fun recognize(
        photos: List<ByteArray>,
        text: String?,
        photoIds: List<String>,
        history: List<String>,
        items: List<Pair<String, Double>>?,
    ): Recognition = check(http.submitFormWithBinaryData(
        url = "$server/api/ai/recognize",
        formData = formData {
            photos.forEachIndexed { i, it ->
                append("photo", it, Headers.build {
                    append(HttpHeaders.ContentType, "image/jpeg")
                    append(HttpHeaders.ContentDisposition, "filename=\"meal-${i + 1}.jpg\"")
                })
            }
            text?.let { append("text", it) }
            photoIds.forEach { append("photoIds", it) }
            history.forEach { append("history", it) }
            items?.let { list ->
                append("items", json.encodeToString(kotlinx.serialization.json.JsonArray.serializer(),
                    kotlinx.serialization.json.JsonArray(list.map { (n, g) ->
                        kotlinx.serialization.json.buildJsonObject {
                            put("name", kotlinx.serialization.json.JsonPrimitive(n))
                            put("grams", kotlinx.serialization.json.JsonPrimitive(g))
                        }
                    })))
            }
        },
    ) { auth() }).body()
}
