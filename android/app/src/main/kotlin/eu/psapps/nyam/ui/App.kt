package eu.psapps.nyam.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import eu.psapps.nyam.api.Api
import eu.psapps.nyam.api.Me
import eu.psapps.nyam.api.Profile
import kotlinx.coroutines.launch

/** What every screen shares: the session, the family, whose diary is shown. */
class AppState(val api: Api) {
    var me by mutableStateOf<Me?>(null)
    var profiles by mutableStateOf<List<Profile>>(emptyList())
    var profileId by mutableStateOf<String?>(null)
    var signedIn by mutableStateOf(api.token != null)

    /** Bumped after a change, so that open screens load again. */
    var version by mutableIntStateOf(0)

    val profile: Profile? get() = profiles.find { it.id == profileId }
    val editable: List<Profile> get() = profiles.filter { it.editable }

    /** The header chips: the whole family, or only one's own diary when the person chose so in Settings (web). */
    fun shown(list: List<Profile>): List<Profile> {
        val m = me ?: return list
        if (m.showFamily) return list
        return list.filter { it.id == m.profileId }.ifEmpty { list }
    }

    suspend fun load() {
        val m = api.me()
        me = m
        profiles = api.profiles()
        if (profileId == null || shown(profiles).none { it.id == profileId }) {
            profileId = m.profileId ?: profiles.firstOrNull { it.editable }?.id ?: profiles.firstOrNull()?.id
        }
    }

    fun changed() {
        version++
    }

    suspend fun signOut() {
        api.logout()
        me = null
        profiles = emptyList()
        profileId = null
        signedIn = false
    }
}

@Composable
fun App(state: AppState) {
    val c = Nyam.c
    Box(Modifier.fillMaxSize().background(c.bg)) {
        if (!state.signedIn || state.api.token == null) {
            LoginScreen(state)
        } else {
            var error by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(state.signedIn) {
                runCatching { state.load() }.onFailure { e ->
                    if (state.api.token == null) state.signedIn = false else error = errorText(e)
                }
            }
            if (state.me == null) {
                Column(Modifier.fillMaxSize().statusBarsPadding().padding(24.dp)) {
                    Loading()
                    ErrorText(error)
                }
            } else {
                Main(state)
            }
        }
    }
}

private val TABS = listOf(
    Triple("today", "Сегодня", "today"),
    Triple("progress", "Прогресс", "chart"),
    Triple("add", "", "plus"),
    Triple("family", "Семья", "family"),
    Triple("more", "Ещё", "more"),
)

@Composable
private fun Main(state: AppState) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route?.substringBefore('?') ?: "today"
    Box(Modifier.fillMaxSize()) {
        NavHost(nav, startDestination = "today", modifier = Modifier.fillMaxSize()) {
            composable("today") { TodayScreen(state, onAdd = { day, meal -> nav.navigate("add?day=$day&meal=$meal") }) }
            composable("add?day={day}&meal={meal}") { back ->
                AddScreen(state, back.arguments?.getString("day")?.takeIf { it != "null" },
                    back.arguments?.getString("meal")?.takeIf { it != "null" && it.isNotBlank() },
                    onDone = { nav.popBackStack("today", inclusive = false) })
            }
            composable("progress") { ProgressScreen(state) }
            composable("family") { FamilyScreen(state, onOpen = { nav.navigate("today") { popUpTo("today") } }) }
            composable("more") { MoreScreen(state) }
        }
        if (route != "add") TabBar(nav, route)
    }
}

@Composable
private fun TabBar(nav: NavHostController, route: String) {
    val c = Nyam.c
    Box(Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = 12.dp), contentAlignment = Alignment.BottomCenter) {
        Row(
            Modifier
                .shadow(16.dp, CircleShape, ambientColor = c.ink.copy(alpha = 0.2f), spotColor = c.ink.copy(alpha = 0.2f))
                .clip(CircleShape)
                .background(c.surface)
                .border(1.dp, c.line, CircleShape)
                .padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TABS.forEach { (r, label, ic) ->
                if (r == "add") {
                    Box(
                        Modifier
                            .padding(horizontal = 4.dp)
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(c.accent)
                            .clickable { nav.navigate("add?day=null&meal=null") },
                        contentAlignment = Alignment.Center,
                    ) { Ic("plus", c.accentInk, size = 28.dp, description = "Добавить еду") }
                } else {
                    val active = route == r
                    Column(
                        Modifier
                            .width(64.dp)
                            .clip(CircleShape)
                            .background(if (active) c.accentSoft else c.surface)
                            .clickable {
                                nav.navigate(r) {
                                    popUpTo("today") { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Ic(ic, if (active) c.accent else c.ink2, size = 22.dp)
                        Text(label, style = MaterialTheme.typography.labelSmall, color = if (active) c.accent else c.ink2)
                    }
                }
            }
        }
    }
}

@Composable
fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Nyam.c.accent,
    unfocusedBorderColor = Nyam.c.line,
    focusedContainerColor = Nyam.c.surface2,
    unfocusedContainerColor = Nyam.c.surface2,
    cursorColor = Nyam.c.accent,
)

@Composable
private fun LoginScreen(state: AppState) {
    val c = Nyam.c
    val scope = rememberCoroutineScope()
    var login by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun submit() {
        if (busy || login.isBlank() || password.isBlank()) return
        busy = true
        error = null
        scope.launch {
            runCatching { state.api.login(login.trim(), password, "${Build.MANUFACTURER} ${Build.MODEL}") }
                .onSuccess { state.signedIn = true }
                .onFailure { error = errorText(it) }
            busy = false
        }
    }
    Column(
        Modifier.fillMaxSize().statusBarsPadding().imePadding().padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(64.dp).clip(CircleShape).background(c.accent), contentAlignment = Alignment.Center) {
            Ic("heart", c.accentInk, size = 30.dp)
        }
        Spacer(Modifier.height(20.dp))
        Text("Nyam", style = MaterialTheme.typography.headlineLarge, color = c.ink)
        Text("Дневник питания семьи", style = MaterialTheme.typography.bodyLarge, color = c.ink2)
        Spacer(Modifier.height(28.dp))
        OutlinedTextField(login, { login = it }, Modifier.fillMaxWidth(), label = { Text("Логин") }, singleLine = true,
            shape = MaterialTheme.shapes.extraLarge, colors = fieldColors(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next))
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("Пароль") },
            singleLine = true, shape = MaterialTheme.shapes.extraLarge, colors = fieldColors(),
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { submit() }))
        ErrorText(error)
        Spacer(Modifier.height(20.dp))
        PrimaryButton(if (busy) "Входим…" else "Войти", Modifier.fillMaxWidth(), enabled = !busy) { submit() }
        Spacer(Modifier.height(16.dp))
        Text(state.api.server.removePrefix("https://"), Modifier.align(Alignment.CenterHorizontally),
            style = MaterialTheme.typography.bodySmall, color = c.ink3, fontWeight = FontWeight.Medium)
    }
}
