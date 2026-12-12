package eu.psapps.nyam.ui

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.psapps.nyam.api.EntryInput
import eu.psapps.nyam.api.Food
import eu.psapps.nyam.api.FoodInput
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.tasks.await
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import eu.psapps.nyam.api.Frequent
import eu.psapps.nyam.api.ItemInput
import eu.psapps.nyam.api.MealSlot
import eu.psapps.nyam.api.NamedEstimate
import eu.psapps.nyam.api.RecognizedItem
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The meal whose start is the latest one not after now (as the web app's guessMeal). */
fun guessMeal(slots: List<MealSlot>, now: LocalTime = LocalTime.now()): String? {
    fun start(s: MealSlot) = s.startsAt?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
    return slots.filter { start(it)?.let { t -> !t.isAfter(now) } == true }.maxByOrNull { start(it)!! }?.key
        ?: slots.filter { start(it) != null }.maxByOrNull { start(it)!! }?.key
        ?: slots.firstOrNull()?.key
}

private class Msg(val mine: Boolean, val text: String?, val photos: List<ByteArray> = emptyList(), val error: Boolean = false)

/** Photos in one conversation, as the server allows. */
private const val MAX_PHOTOS = 6

private class Row(val item: RecognizedItem, grams: Double) {
    var grams by mutableStateOf(grams)
    val kcal get() = (item.food?.kcal ?: item.estimate.kcal) * grams / 100
}

@Composable
fun AddScreen(state: AppState, dayArg: String?, mealArg: String?, onDone: () -> Unit) {
    val c = Nyam.c
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val day = dayArg ?: LocalDate.now().toString()
    val profile = state.profile?.takeIf { it.editable } ?: state.editable.firstOrNull()
    var slots by remember { mutableStateOf<List<MealSlot>>(emptyList()) }
    var meal by remember { mutableStateOf(mealArg) }
    var frequent by remember { mutableStateOf<List<Frequent>>(emptyList()) }
    var aiOn by remember { mutableStateOf(true) }
    var search by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var toast by remember { mutableStateOf<String?>(null) }
    var picked by remember { mutableStateOf<Food?>(null) }
    var newFood by remember { mutableStateOf<NewFoodDraft?>(null) }

    fun scan() {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E)
            .enableAutoZoom()
            .build()
        scope.launch {
            val code = try {
                GmsBarcodeScanning.getClient(context, options).startScan().await().rawValue
            } catch (e: Exception) {
                if (e !is kotlinx.coroutines.CancellationException) error = "Сканер недоступен: нужны сервисы Google Play"
                null
            } ?: return@launch
            toast = "Ищу продукт…"
            runCatching { state.api.barcode(code) }
                .onSuccess { r ->
                    search = true
                    if (r.food != null) {
                        newFood = null
                        picked = r.food
                    } else {
                        picked = null
                        newFood = NewFoodDraft(code, r.hint?.name ?: "", r.hint?.brand ?: "")
                        toast = "Этого штрихкода нет в базах — сфотографируй этикетку"
                    }
                }
                .onFailure { error = errorText(it) }
        }
    }

    LaunchedEffect(profile?.id) {
        val id = profile?.id ?: return@LaunchedEffect
        runCatching {
            slots = state.api.mealSlots(id)
            if (meal == null || slots.none { it.key == meal }) meal = guessMeal(slots)
            aiOn = state.api.aiStatus().enabled
        }.onFailure { error = errorText(it) }
    }
    LaunchedEffect(profile?.id, meal) {
        val id = profile?.id ?: return@LaunchedEffect
        frequent = runCatching { state.api.frequent(id, meal) }.getOrDefault(emptyList())
    }
    LaunchedEffect(toast) {
        if (toast != null) { delay(2500); toast = null }
    }
    val mealName = slots.find { it.key == meal }?.title ?: ""

    suspend fun save(items: List<ItemInput>, source: String, prompt: String? = null, photoIds: List<String>? = null): Boolean {
        val id = profile?.id ?: return false
        val m = meal ?: return false
        return runCatching {
            state.api.addMeal(id, EntryInput(day, m, source, items, prompt, photoIds))
            state.changed()
        }.onFailure { error = errorText(it) }.isSuccess
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp, 8.dp, 16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIcon("left", "Назад", onClick = onDone)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(if (search || !aiOn) "Найти в базе" else "Что съел?", style = MaterialTheme.typography.titleLarge,
                    color = c.ink)
                Text("${profile?.name ?: ""} · ${dayTitle(LocalDate.parse(day)).lowercase()}",
                    style = MaterialTheme.typography.bodySmall, color = c.ink2)
            }
            RoundIcon("barcode", "Штрихкод") { scan() }
            Spacer(Modifier.width(8.dp))
            if (aiOn) SoftButton(if (search) "Чат с ИИ" else "База", icon = if (search) "sparkle" else "search") {
                search = !search
            }
        }
        if (state.shown(state.editable).size > 1) ProfileChips(state, state.editable)
        if (slots.size > 1) {
            ChipRow { slots.forEach { s -> Chip(s.title, s.key == meal) { meal = s.key } } }
            Spacer(Modifier.height(12.dp))
        }
        if (frequent.isNotEmpty()) {
            SectionTitle("Часто в «$mealName»", Modifier.padding(horizontal = 16.dp))
            ChipRow {
                frequent.forEach { f ->
                    QuickCard(f.name, "${n(f.grams)} г · ${n(f.kcal)} ккал") {
                        scope.launch {
                            if (save(listOf(ItemInput(foodId = f.foodId, grams = f.grams)), "MANUAL")) {
                                toast = "${f.name} — в «$mealName»"
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        Box(Modifier.weight(1f)) {
            if (search || !aiOn) {
                val draft = newFood
                if (draft != null) {
                    NewFoodPane(state, draft, aiOn, onCancel = { newFood = null }, onCreated = { newFood = null; picked = it })
                } else SearchPane(state, picked, onPicked = { picked = it }, onScan = { scan() }, onPick = { food, grams ->
                    scope.launch {
                        if (save(listOf(ItemInput(foodId = food.id, grams = grams)), "MANUAL")) onDone()
                    }
                })
            } else {
                ChatPane(state, mealName, onSave = { rows, prompt, photoIds ->
                    scope.launch {
                        val items = rows.map { r ->
                            val f = r.item.food
                            if (f != null) ItemInput(foodId = f.id, grams = r.grams)
                            else ItemInput(estimate = NamedEstimate(r.item.name, r.item.estimate.kcal,
                                r.item.estimate.protein, r.item.estimate.fat, r.item.estimate.carbs,
                                r.item.estimate.sugar, r.item.estimate.fiber, r.item.estimate.salt,
                                r.item.estimate.caffeine), grams = r.grams)
                        }
                        if (save(items, "PHOTO".takeIf { photoIds.isNotEmpty() } ?: "TEXT", prompt, photoIds)) onDone()
                    }
                })
            }
            toast?.let {
                Text(it, Modifier.align(Alignment.TopCenter).padding(8.dp).clip(CircleShape).background(c.ink)
                    .padding(horizontal = 16.dp, vertical = 10.dp), color = c.surface,
                    style = MaterialTheme.typography.labelMedium)
            }
        }
        error?.let { Box(Modifier.padding(horizontal = 16.dp)) { ErrorText(it) } }
    }
}

@Composable
private fun QuickCard(title: String, subtitle: String, onClick: () -> Unit) {
    val c = Nyam.c
    Column(
        Modifier
            .width(170.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(c.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.ink2, maxLines = 1)
    }
}

@Composable
private fun ChatPane(state: AppState, mealName: String, onSave: (List<Row>, String?, List<String>) -> Unit) {
    val c = Nyam.c
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val messages = remember { mutableStateListOf<Msg>() }
    val history = remember { mutableStateListOf<String>() }
    var photoIds by remember { mutableStateOf<List<String>>(emptyList()) }
    var rows by remember { mutableStateOf<List<Row>?>(null) }
    var text by remember { mutableStateOf("") }
    val photos = remember { mutableStateListOf<ByteArray>() }
    var busy by remember { mutableStateOf(false) }
    // Messages written while Claude is still answering: they go together as soon as it is done.
    val queue = remember { ArrayList<Pair<String?, List<ByteArray>>>() }
    var queuedPhotos by remember { mutableStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    val list = rememberLazyListState()

    val cameraUri by lazy { Photos.cameraUri(context) }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) Photos.shrink(context, cameraUri)?.let { photos.add(it) }
    }
    val room = MAX_PHOTOS - photoIds.size - photos.size - queuedPhotos
    val pickPhotos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_PHOTOS)) { uris: List<Uri> ->
        if (uris.size > room) messages += Msg(false, "Не больше $MAX_PHOTOS фото в одной записи", error = true)
        uris.take(room.coerceAtLeast(0)).forEach { u -> Photos.shrink(context, u)?.let { photos.add(it) } }
    }

    /** Sends what is queued, all of it at once, until nothing is left. */
    suspend fun flush() {
        busy = true
        while (queue.isNotEmpty()) {
            val batch = queue.toList()
            queue.clear()
            queuedPhotos = 0
            val message = batch.mapNotNull { it.first }.joinToString("\n").ifBlank { null }
            runCatching {
                state.api.recognize(batch.flatMap { it.second }, message, photoIds, history.toList(),
                    rows?.map { it.item.name to it.grams })
            }.onSuccess { r ->
                photoIds = r.photoIds
                if (message != null) history += message
                rows = r.items.map { Row(it, it.grams) }
                messages += Msg(false, r.comment ?: if (r.items.isEmpty()) "Не нашёл еды — опиши словами?" else "Вот что получилось. Поправь граммы или напиши, что не так.")
            }.onFailure { messages += Msg(false, errorText(it), error = true) }
        }
        busy = false
    }

    fun send() {
        val message = text.trim().ifBlank { null }
        if (message == null && photos.isEmpty()) return
        val sending = photos.toList()
        messages += Msg(true, message, sending)
        queue += message to sending
        queuedPhotos += sending.size
        text = ""
        photos.clear()
        if (!busy) scope.launch { flush() }
    }

    LaunchedEffect(messages.size, rows, busy) {
        val count = list.layoutInfo.totalItemsCount
        if (count > 0) list.animateScrollToItem(count - 1)
    }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f), state = list, contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (messages.isEmpty()) {
                item {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(c.accentSoft).padding(16.dp)) {
                        Text("Расскажи, что съел", color = c.accent, style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.height(4.dp))
                        Text("Сфотографируй тарелку или напиши словами — я разложу на продукты и граммы. Ошибся — поправь в чате: «котлета была больше», «без масла».",
                            style = MaterialTheme.typography.bodyMedium, color = c.ink)
                    }
                }
            }
            items(messages) { m -> Bubble(m) }
            if (busy) item { Bubble(Msg(false, "Смотрю…")) }
            rows?.takeIf { it.isNotEmpty() }?.let { rs ->
                item {
                    Card(padding = 16.dp) {
                        rs.forEachIndexed { i, r ->
                            if (i > 0) HorizontalDivider(color = c.line)
                            Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(r.item.name, style = MaterialTheme.typography.labelLarge, color = c.ink,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text("${n(r.kcal)} ккал", style = MaterialTheme.typography.bodySmall, color = c.ink2)
                                }
                                Stepper(r.grams) { r.grams = it }
                            }
                        }
                        HorizontalDivider(color = c.line)
                        Text("Итого: ${n(rs.sumOf { it.kcal })} ккал", Modifier.padding(vertical = 10.dp),
                            style = MaterialTheme.typography.labelLarge, color = c.ink)
                        PrimaryButton(if (saving) "Сохраняю…" else "Записать в «$mealName»", Modifier.fillMaxWidth(),
                            enabled = !saving, icon = "check") {
                            saving = true
                            onSave(rs, history.joinToString("\n").ifBlank { null }, photoIds)
                        }
                    }
                }
            }
        }
        Column(Modifier.navigationBarsPadding().padding(12.dp)) {
            if (photos.isNotEmpty()) {
                Row(Modifier.padding(bottom = 8.dp).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    photos.toList().forEach { bytes ->
                        val bmp = remember(bytes) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size).asImageBitmap() }
                        Box {
                            Image(bmp, null, Modifier.size(80.dp).clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.Crop)
                            Box(Modifier.align(Alignment.TopEnd).size(24.dp).clip(CircleShape).background(c.ink)
                                .clickable { photos.remove(bytes) }, contentAlignment = Alignment.Center) {
                                Ic("close", c.surface, size = 14.dp)
                            }
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(c.surface).padding(6.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Box(Modifier.size(48.dp).clip(CircleShape).background(c.accentSoft)
                    .clickable(enabled = room > 0) { takePhoto.launch(cameraUri) },
                    contentAlignment = Alignment.Center) { Ic("camera", c.accent, description = "Снять на камеру") }
                Spacer(Modifier.width(6.dp))
                Box(Modifier.size(48.dp).clip(CircleShape).background(c.accentSoft)
                    .clickable(enabled = room > 0) {
                        pickPhotos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    contentAlignment = Alignment.Center) { Ic("photo", c.accent, description = "Фото из галереи") }
                Spacer(Modifier.width(6.dp))
                OutlinedTextField(text, { text = it.take(1000) }, Modifier.weight(1f).heightIn(min = 48.dp, max = 140.dp),
                    placeholder = { Text(if (rows == null) "Например: борщ и хлеб" else "Уточнить…", color = c.ink3) },
                    shape = RoundedCornerShape(24.dp), colors = fieldColors())
                Spacer(Modifier.width(6.dp))
                val canSend = text.isNotBlank() || photos.isNotEmpty()
                Box(Modifier.size(48.dp).clip(CircleShape).background(if (canSend) c.accent else c.accent.copy(alpha = 0.4f))
                    .clickable(enabled = canSend) { send() }, contentAlignment = Alignment.Center) {
                    Ic("send", c.accentInk, description = "Отправить")
                }
            }
        }
    }
}

@Composable
private fun Bubble(m: Msg) {
    val c = Nyam.c
    Box(Modifier.fillMaxWidth(), contentAlignment = if (m.mine) Alignment.CenterEnd else Alignment.CenterStart) {
        Column(horizontalAlignment = if (m.mine) Alignment.End else Alignment.Start,
            modifier = Modifier.padding(start = if (m.mine) 48.dp else 0.dp, end = if (m.mine) 0.dp else 48.dp)) {
            if (m.photos.size == 1) {
                val bytes = m.photos[0]
                val bmp = remember(bytes) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size).asImageBitmap() }
                Image(bmp, null, Modifier.heightIn(max = 220.dp).clip(RoundedCornerShape(20.dp)), contentScale = ContentScale.Fit)
                Spacer(Modifier.height(6.dp))
            } else if (m.photos.size > 1) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    m.photos.forEach { bytes ->
                        val bmp = remember(bytes) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size).asImageBitmap() }
                        Image(bmp, null, Modifier.size(110.dp).clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.Crop)
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
            if (m.text != null) {
                Text(
                    m.text,
                    Modifier
                        .clip(RoundedCornerShape(22.dp))
                        .background(if (m.mine) c.accent else if (m.error) c.danger.copy(alpha = 0.1f) else c.surface)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    color = if (m.mine) c.accentInk else if (m.error) c.danger else c.ink,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun SearchPane(state: AppState, picked: Food?, onPicked: (Food?) -> Unit, onScan: () -> Unit,
    onPick: (Food, Double) -> Unit) {
    val c = Nyam.c
    var q by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<List<Food>>(emptyList()) }
    var grams by remember(picked?.id) { mutableStateOf(100.0) }
    LaunchedEffect(q) {
        if (q.trim().length < 2) { found = emptyList(); return@LaunchedEffect }
        delay(250)
        found = runCatching { state.api.searchFoods(q.trim()) }.getOrDefault(emptyList())
    }
    val p = picked
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        if (p != null) {
            Card {
                Text(p.name, style = MaterialTheme.typography.titleMedium, color = c.ink)
                p.brand?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.ink2) }
                Text("${n(p.kcal)} ккал на 100 г", style = MaterialTheme.typography.bodySmall, color = c.ink2)
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Stepper(grams) { grams = it }
                    Spacer(Modifier.weight(1f))
                    Text("${n(p.kcal * grams / 100)} ккал", style = MaterialTheme.typography.titleMedium, color = c.ink)
                }
                Spacer(Modifier.height(16.dp))
                PrimaryButton("Записать", Modifier.fillMaxWidth(), icon = "check") { onPick(p, grams) }
                Spacer(Modifier.height(8.dp))
                SoftButton("Другой продукт") { onPicked(null) }
                if (p.source == "OFF") {
                    Spacer(Modifier.height(8.dp))
                    Text("Данные: Open Food Facts", style = MaterialTheme.typography.labelSmall, color = c.ink3)
                }
            }
            return@Column
        }
        OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), placeholder = { Text("Продукт или блюдо") },
            leadingIcon = { Ic("search", c.ink2) }, singleLine = true, shape = RoundedCornerShape(24.dp),
            colors = fieldColors())
        Spacer(Modifier.height(8.dp))
        SoftButton("Сканировать штрихкод", icon = "barcode", onClick = onScan)
        Spacer(Modifier.height(8.dp))
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            items(found) { f ->
                ListRow(f.name, f.brand, "${n(f.kcal)} ккал") { onPicked(f) }
                HorizontalDivider(color = c.line)
            }
            if (q.trim().length >= 2 && found.isEmpty()) {
                item { Text("Ничего не нашлось", Modifier.padding(12.dp), color = c.ink2) }
            }
        }
    }
}

/** A food to create from a package: the scanned code and what Open Food Facts may know of its name. */
data class NewFoodDraft(val barcode: String?, val name: String, val brand: String)

@Composable
internal fun NewFoodPane(state: AppState, draft: NewFoodDraft, aiOn: Boolean, onCancel: () -> Unit, onCreated: (Food) -> Unit) {
    val c = Nyam.c
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(draft.name) }
    var brand by remember { mutableStateOf(draft.brand) }
    val values = remember { mutableStateListOf("", "", "", "", "", "", "") } // kcal, protein, fat, carbs, fiber, sugar, salt
    val labels = listOf("Ккал на 100 г", "Белки, г", "Жиры, г", "Углеводы, г", "Клетчатка, г", "Сахар, г", "Соль, г")
    var note by remember { mutableStateOf<String?>(null) }
    var reading by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    val uri by lazy { Photos.cameraUri(context) }
    val takeLabel = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val bytes = if (ok) Photos.shrink(context, uri) else null
        if (bytes != null) {
            reading = true
            note = null
            scope.launch {
                runCatching { state.api.readLabel(bytes) }
                    .onSuccess { l ->
                        if (name.isBlank()) name = l.name ?: ""
                        if (brand.isBlank()) brand = l.brand ?: ""
                        listOf(l.kcal, l.protein, l.fat, l.carbs, l.fiber, l.sugar, l.salt).forEachIndexed { i, v ->
                            if (v != null) values[i] = n1(v)
                        }
                        note = l.comment ?: if (l.found) "Заполнил по этикетке — проверь цифры" else "Не нашёл таблицу пищевой ценности"
                    }
                    .onFailure { note = errorText(it) }
                reading = false
            }
        }
    }
    fun num(i: Int) = values[i].replace(',', '.').trim().toDoubleOrNull()
    val ready = name.isNotBlank() && (0..3).all { num(it) != null } && !saving

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Новый продукт", style = MaterialTheme.typography.titleMedium, color = c.ink)
                    draft.barcode?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.ink2) }
                }
                RoundIcon("close", "Отмена", onClick = onCancel)
            }
            if (aiOn) {
                Spacer(Modifier.height(12.dp))
                SoftButton(if (reading) "Читаю этикетку…" else "Сфотографировать этикетку", icon = "camera") {
                    if (!reading) takeLabel.launch(uri)
                }
            }
            note?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.accentSoft).padding(12.dp),
                    style = MaterialTheme.typography.bodySmall, color = c.ink)
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(name, { name = it.take(200) }, Modifier.fillMaxWidth(), label = { Text("Название") },
                singleLine = true, shape = RoundedCornerShape(16.dp), colors = fieldColors())
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(brand, { brand = it.take(100) }, Modifier.fillMaxWidth(), label = { Text("Марка") },
                singleLine = true, shape = RoundedCornerShape(16.dp), colors = fieldColors())
            labels.indices.chunked(2).forEach { pair ->
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { i ->
                        OutlinedTextField(values[i], { values[i] = it.filter { ch -> ch.isDigit() || ch == ',' || ch == '.' }.take(6) },
                            Modifier.weight(1f), label = { Text(labels[i]) }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(16.dp), colors = fieldColors())
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(16.dp))
            PrimaryButton(if (saving) "Сохраняю…" else "Сохранить продукт", Modifier.fillMaxWidth(), enabled = ready) {
                saving = true
                scope.launch {
                    runCatching {
                        state.api.createFood(FoodInput(name.trim(), brand.trim().ifBlank { null }, draft.barcode,
                            num(0)!!, num(1)!!, num(2)!!, num(3)!!, num(5), num(4), num(6)))
                    }.onSuccess(onCreated).onFailure { note = errorText(it) }
                    saving = false
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

private fun n1(v: Double): String =
    if (v == Math.floor(v)) v.toLong().toString() else String.format(java.util.Locale.ROOT, "%.1f", v).replace('.', ',')
