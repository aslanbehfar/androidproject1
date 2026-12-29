package ir.behfar.lifemanager

import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import ir.behfar.lifemanager.data.remote.ArianetAuthClient
import ir.behfar.lifemanager.data.remote.ArianetSession
import ir.behfar.lifemanager.data.remote.ArianetRestClient
import ir.behfar.lifemanager.data.remote.FamilyInfo
import ir.behfar.lifemanager.data.remote.SyncScheduler
import ir.behfar.lifemanager.data.local.AccountEntity
import ir.behfar.lifemanager.data.local.DailyNoteEntity
import ir.behfar.lifemanager.data.local.FinanceRecordEntity
import ir.behfar.lifemanager.data.local.LifestyleRecordEntity
import ir.behfar.lifemanager.data.local.TransactionEntity
import ir.behfar.lifemanager.data.local.TaskEntity
import ir.behfar.lifemanager.data.local.FamilyStore
import ir.behfar.lifemanager.data.local.LifeManagerDatabase
import ir.behfar.lifemanager.data.local.LifeManagerRepository
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization

private val Bg = Color(0xFF0B1220)
private val Panel = Color(0xFF151F32)
private val Panel2 = Color(0xFF1B2940)
private val Mint = Color(0xFF42D6B2)
private val Muted = Color(0xFF91A0B8)
private val White = Color(0xFFF4F7FC)
private val Red = Color(0xFFFF8B8B)
private val Blue = Color(0xFF8A9BFF)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1001)
        }
        SyncScheduler.schedulePeriodic(this)
        SyncScheduler.enqueueNow(this)
        val sessionStore = ir.behfar.lifemanager.data.local.SessionStore(this)
        val savedSession = sessionStore.load()
        setContent {
            val database = LifeManagerDatabase.getInstance(this)
            val repository = LifeManagerRepository(database, this)
            val familyStore = FamilyStore(this)
            LifeManagerApp(
                repository = repository,
                familyStore = familyStore,
                initialSession = savedSession,
                persistSession = { session -> sessionStore.save(session) },
                authenticate = { email, password, isSignUp, displayName ->
                    withContext(Dispatchers.IO) {
                        val client = ArianetAuthClient()
                        val authenticated = if (isSignUp) client.signUp(email, password, displayName)
                        else client.signInWithPassword(email, password)
                        if (authenticated != null) {
                            runCatching {
                                ArianetRestClient().upsertProfile(
                                    authenticated,
                                    if (isSignUp) displayName else authenticated.email?.substringBefore("@").orEmpty()
                                )
                            }
                        }
                        authenticated
                    }
                },
                refreshSavedSession = { refreshToken ->
                    withContext(Dispatchers.IO) {
                        ArianetAuthClient().refreshSession(refreshToken)
                    }
                }
            )
        }
    }
}

private data class Tab(
    val title: String,
    val icon: ImageVector
)

private val tabs = listOf(
    Tab("خانه", Icons.Rounded.Home),
    Tab("مالی", Icons.Rounded.AccountBalanceWallet),
    Tab("کارها", Icons.Rounded.CheckCircle),
    Tab("گزارش", Icons.Rounded.BarChart)
)

@Composable
fun LifeManagerApp(
    repository: LifeManagerRepository,
    familyStore: FamilyStore,
    initialSession: ArianetSession?,
    persistSession: (ArianetSession) -> Unit,
    authenticate: suspend (String, String, Boolean, String) -> ArianetSession?,
    refreshSavedSession: suspend (String) -> ArianetSession?
) {

    val appContext = LocalContext.current.applicationContext
    var selected by remember { mutableIntStateOf(0) }
    var showAccounts by remember { mutableStateOf(false) }
    var activeModule by remember { mutableStateOf("more") }
    var session by remember { mutableStateOf(initialSession) }
    var familySpaceId by remember { mutableStateOf<String?>(null) }
    var familyName by remember { mutableStateOf("") }
    var showFamily by remember { mutableStateOf(false) }

    LaunchedEffect(session?.userId) {
        val userId = session?.userId
        familySpaceId = userId?.let(familyStore::activeSpaceId)
        familyName = userId?.let(familyStore::activeFamilyName).orEmpty()
    }

    LaunchedEffect(initialSession?.refreshToken) {
        val token = initialSession?.refreshToken
        if (!token.isNullOrBlank()) {
            try {
                val refreshed = refreshSavedSession(token)
                if (refreshed != null) {
                    session = refreshed
                    persistSession(refreshed)
                }
            } catch (_: Exception) {
                // Keep the encrypted cached session so the app remains usable offline.
            }
        }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Mint,
            secondary = Blue,
            background = Bg,
            surface = Panel,
            onBackground = White,
            onSurface = White
        )
    ) {

        CompositionLocalProvider(
            LocalLayoutDirection provides LayoutDirection.Rtl,
            LocalTextStyle provides LocalTextStyle.current.copy(
                fontFamily = FontFamily.SansSerif,
                textDirection = TextDirection.ContentOrRtl
            )
        ) {

            if (session == null) {

                AuthScreen(
                    authenticate = authenticate,
                    onAuthenticated = {
                        session = it
                        persistSession(it)
                        SyncScheduler.enqueueNow(appContext)
                    }
                )

            } else {

                Scaffold(
                    containerColor = Bg,
                    bottomBar = {

                        NavigationBar(
                            containerColor = Panel,
                            contentColor = White
                        ) {

                            tabs.forEachIndexed { index, tab ->

                                NavigationBarItem(
                                    selected = selected == index,
                                    onClick = {
                                        selected = index
                                    },
                                    icon = {
                                        Icon(
                                            tab.icon,
                                            contentDescription = tab.title
                                        )
                                    },
                                    label = {
                                        Text(
                                            tab.title,
                                            fontSize = 11.sp
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = Mint,
                                        selectedTextColor = Mint,
                                        indicatorColor = Panel2,
                                        unselectedIconColor = Muted,
                                        unselectedTextColor = Muted
                                    )
                                )
                            }
                        }
                    }
                ) { padding ->
                    // Apply Scaffold's safe content insets to every destination so screens
                    // never render underneath the status bar or bottom navigation bar.
                    Box(Modifier.fillMaxSize().padding(padding)) {
                        if (showFamily) {
                            FamilyScreen(
                                session = session!!,
                                repository = repository,
                                activeSpaceId = familySpaceId,
                                activeFamilyName = familyName,
                                onBack = { showFamily = false },
                                onFamilyChanged = { id, name ->
                                    familySpaceId = id
                                    familyName = name
                                    if (id == null) familyStore.clearActiveFamily(session!!.userId) else familyStore.setActiveFamily(session!!.userId, id, name)
                                    SyncScheduler.enqueueNow(appContext)
                                }
                            )
                        } else when (selected) {
                            0 -> Dashboard(
                                modifier = Modifier,
                                onNavigate = { selected = it },
                                userId = session!!.userId,
                                repository = repository,
                                familySpaceId = familySpaceId,
                                onOpenFamily = { showFamily = true },
                                onOpenModule = { module -> activeModule = module; selected = 4 }
                            )
                            1 -> if (showAccounts) {
                                AccountsScreen(
                                    userId = session!!.userId,
                                    repository = repository,
                                    familySpaceId = familySpaceId,
                                    onBack = { showAccounts = false }
                                )
                            } else {
                                FinanceScreen(userId = session!!.userId, repository = repository, familySpaceId = familySpaceId, onOpenAccounts = { showAccounts = true })
                            }
                            2 -> TaskHubScreen(
                                userId = session!!.userId,
                                repository = repository,
                                familySpaceId = familySpaceId
                            )
                            3 -> ReportsScreen(userId = session!!.userId, repository = repository, familySpaceId = familySpaceId)
                            else -> when (activeModule) {
                                "vehicle" -> LifestyleScreen(session!!.userId, repository, "vehicle", onBack = { selected = 0 })
                                "health" -> LifestyleScreen(session!!.userId, repository, "health", onBack = { selected = 0 })
                                "events" -> LifestyleScreen(session!!.userId, repository, "events", onBack = { selected = 0 })
                                "habits" -> LifestyleScreen(session!!.userId, repository, "habits", onBack = { selected = 0 })
                                "goals" -> LifestyleScreen(session!!.userId, repository, "goals", onBack = { selected = 0 })
                                "installments" -> FinanceRecordsScreen(session!!.userId, repository, "installments", familySpaceId) { selected = 0 }
                                else -> Dashboard(
                                    modifier = Modifier,
                                    onNavigate = { selected = it },
                                    userId = session!!.userId,
                                    repository = repository,
                                    familySpaceId = familySpaceId,
                                    onOpenFamily = { showFamily = true },
                                    onOpenModule = { module -> activeModule = module; selected = 4 }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FamilyScreen(
    session: ArianetSession,
    repository: LifeManagerRepository,
    activeSpaceId: String?,
    activeFamilyName: String,
    onBack: () -> Unit,
    onFamilyChanged: (String?, String) -> Unit
) {
    val appContext = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val client = remember { ArianetRestClient() }
    var families by remember { mutableStateOf<List<FamilyInfo>>(emptyList()) }
    var familyName by remember { mutableStateOf("") }
    var joinCode by remember { mutableStateOf("") }
    var inviteCode by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(session.userId) {
        loading = true
        try {
            families = withContext(Dispatchers.IO) { client.getFamilies(session) }
            val active = families.firstOrNull { it.id == activeSpaceId }
            if (active != null) onFamilyChanged(active.id, active.name)
        } catch (e: Exception) {
            error = e.message ?: "دریافت اطلاعات خانواده انجام نشد."
        } finally {
            loading = false
        }
    }

    Column(
        Modifier.fillMaxSize().background(Bg).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, "بازگشت", tint = White) }
            Text("فضای خانوادگی", color = White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
        }

        if (activeSpaceId != null) {
            Column(
                Modifier.fillMaxWidth().background(Panel2, RoundedCornerShape(18.dp)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.Groups, null, tint = Mint, modifier = Modifier.size(32.dp))
                Text(activeFamilyName.ifBlank { "خانواده من" }, color = White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text("حساب‌ها و موجودی‌های مالی این فضا برای همه اعضا مشترک است.", color = Muted, fontSize = 12.sp)
                families.firstOrNull { it.id == activeSpaceId }?.let {
                    Text(if (it.role == "owner") "نقش شما: مدیر خانواده" else "نقش شما: عضو خانواده", color = Mint, fontSize = 12.sp)
                }
                Button(
                    onClick = {
                        scope.launch {
                            loading = true
                            error = null
                            try {
                                inviteCode = withContext(Dispatchers.IO) { client.createFamilyInvite(activeSpaceId, session) }
                                message = "کد دعوت جدید ساخته شد."
                            } catch (e: Exception) {
                                error = e.message ?: "ساخت کد دعوت انجام نشد."
                            } finally { loading = false }
                        }
                    },
                    enabled = !loading && families.firstOrNull { it.id == activeSpaceId }?.role == "owner"
                ) { Icon(Icons.Rounded.PersonAddAlt, null); Spacer(Modifier.width(6.dp)); Text("ساخت کد دعوت") }
                inviteCode?.let { code ->
                    Text("کد دعوت را برای اعضای خانواده بفرست:", color = Muted, fontSize = 12.sp)
                    Text(code, color = Mint, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                    Text("اعتبار کد: ۱۴ روز", color = Muted, fontSize = 11.sp)
                }
                TextButton(onClick = {
                    onFamilyChanged(null, "")
                    inviteCode = null
                    message = "نمایش خانواده غیرفعال شد؛ داده‌های قبلی حذف نمی‌شوند."
                }) { Text("خروج از فضای فعال", color = Red) }
            }
        } else {
            Column(
                Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(16.dp)).padding(15.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("ایجاد خانواده", color = White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text("با ایجاد خانواده، حساب‌های مالی فعلی‌ات به فضای مشترک منتقل می‌شوند.", color = Muted, fontSize = 12.sp)
                OutlinedTextField(
                    value = familyName,
                    onValueChange = { familyName = it },
                    label = { Text("نام خانواده") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Button(
                    onClick = {
                        scope.launch {
                            loading = true; error = null; message = null
                            try {
                                val family = withContext(Dispatchers.IO) { client.createFamily(familyName.trim(), session) }
                                families = withContext(Dispatchers.IO) { client.getFamilies(session) }
                                inviteCode = client.lastCreatedInviteCode
                                repository.moveFinancialDataToFamily(session.userId, family.id)
                                onFamilyChanged(family.id, family.name)
                                message = "خانواده ساخته شد. کد دعوت را برای اعضا بفرست."
                                SyncScheduler.enqueueNow(appContext)
                            } catch (e: Exception) {
                                error = e.message ?: "ساخت خانواده انجام نشد."
                            } finally { loading = false }
                        }
                    },
                    enabled = !loading && familyName.trim().length >= 2,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("ایجاد فضای خانوادگی") }
            }
            Column(
                Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(16.dp)).padding(15.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("عضویت با کد دعوت", color = White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                OutlinedTextField(
                    value = joinCode,
                    onValueChange = { joinCode = it.uppercase().filter { ch -> ch.isLetterOrDigit() }.take(10) },
                    label = { Text("کد دعوت خانواده") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Button(
                    onClick = {
                        scope.launch {
                            loading = true; error = null; message = null
                            try {
                                val id = withContext(Dispatchers.IO) { client.joinFamily(joinCode, session) }
                                families = withContext(Dispatchers.IO) { client.getFamilies(session) }
                                val family = families.firstOrNull { it.id == id }
                                val name = family?.name ?: "خانواده مشترک"
                                repository.moveFinancialDataToFamily(session.userId, id)
                                onFamilyChanged(id, name)
                                message = "با موفقیت عضو خانواده شدی. حساب‌های مالی فعلی‌ات مشترک شدند."
                                joinCode = ""
                                SyncScheduler.enqueueNow(appContext)
                            } catch (e: Exception) {
                                error = e.message ?: "عضویت در خانواده انجام نشد."
                            } finally { loading = false }
                        }
                    },
                    enabled = !loading && joinCode.length >= 6,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("پیوستن به خانواده") }
            }
        }

        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { Text(it, color = Red, fontSize = 12.sp) }
        message?.let { Text(it, color = Mint, fontSize = 12.sp) }
        if (families.isNotEmpty()) {
            Text("فضاهای خانوادگی شما", color = White, fontWeight = FontWeight.SemiBold)
            families.forEach { family ->
                Row(
                    Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp))
                        .clickable { onFamilyChanged(family.id, family.name) }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(family.name, color = White)
                        Text(if (family.role == "owner") "مدیر" else "عضو", color = Muted, fontSize = 11.sp)
                    }
                    if (family.id == activeSpaceId) Icon(Icons.Rounded.CheckCircle, null, tint = Mint)
                }
            }
        }
    }
}

@Composable
private fun AuthScreen(
    authenticate: suspend (String, String, Boolean, String) -> ArianetSession?,
    onAuthenticated: (ArianetSession) -> Unit
) {
    var mode by remember { mutableStateOf("ورود") }
    var name by remember { mutableStateOf("") }
    var identity by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    Box(
        Modifier.fillMaxSize().background(Bg).padding(horizontal = 20.dp, vertical = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.fillMaxWidth().widthIn(max = 440.dp)
                .background(Panel, RoundedCornerShape(28.dp))
                .padding(horizontal = 22.dp, vertical = 26.dp),
            verticalArrangement = Arrangement.spacedBy(15.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                Modifier.size(74.dp).background(Panel2, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.AutoAwesome, null, tint = Mint, modifier = Modifier.size(37.dp))
            }

            Text("LifeManager", color = White, fontSize = 29.sp, fontWeight = FontWeight.Bold)
            Text(
                if (mode == "ورود") "خوش برگشتی 👋" else "به خانواده LifeManager خوش آمدی",
                color = Mint, fontSize = 15.sp, fontWeight = FontWeight.SemiBold
            )
            Text(
                "مدیریت هوشمند زندگی، کارها و امور مالی",
                color = Muted, fontSize = 12.sp, textAlign = TextAlign.Center
            )

            Row(
                Modifier.fillMaxWidth().background(Bg, RoundedCornerShape(15.dp)).padding(4.dp)
            ) {
                listOf("ورود", "ثبت‌نام").forEach { option ->
                    Box(
                        Modifier.weight(1f)
                            .background(if (mode == option) Panel2 else Color.Transparent, RoundedCornerShape(11.dp))
                            .clickable {
                                mode = option
                                error = null
                                info = null
                            }.padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            option,
                            color = if (mode == option) Mint else Muted,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (mode == "ثبت‌نام") {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("نام نمایشی") },
                    leadingIcon = { Icon(Icons.Rounded.PersonOutline, null, tint = Muted) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(15.dp)
                )
            }

            OutlinedTextField(
                value = identity,
                onValueChange = { identity = it },
                label = { Text("آدرس ایمیل") },
                leadingIcon = { Icon(Icons.Rounded.Email, null, tint = Muted) },
                modifier = Modifier.fillMaxWidth().semantics {
                    contentType = ContentType.Username
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Next
                ),
                shape = RoundedCornerShape(15.dp)
            )

            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("رمز عبور") },
                leadingIcon = { Icon(Icons.Rounded.Lock, null, tint = Muted) },
                modifier = Modifier.fillMaxWidth().semantics {
                    contentType = ContentType.Password
                },
                singleLine = true,
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done
                ),
                trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
                        Icon(
                            if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (showPassword) "مخفی کردن رمز" else "نمایش رمز",
                            tint = Muted
                        )
                    }
                },
                shape = RoundedCornerShape(15.dp)
            )

            error?.let {
                Text(it, color = Red, fontSize = 12.sp, textAlign = TextAlign.Center)
            }
            info?.let {
                Text(it, color = Mint, fontSize = 12.sp, textAlign = TextAlign.Center)
            }

            Button(
                enabled = !busy,
                onClick = {
                    error = null
                    info = null
                    if (!identity.contains("@") || identity.isBlank()) {
                        error = "لطفاً ایمیل معتبر وارد کن."
                    } else if (password.length < 6) {
                        error = "رمز عبور باید حداقل ۶ کاراکتر باشد."
                    } else if (mode == "ثبت‌نام" && name.isBlank()) {
                        error = "نام نمایشی را وارد کن."
                    } else {
                        busy = true
                        scope.launch {
                            try {
                                val result = authenticate(identity.trim(), password, mode == "ثبت‌نام", name.trim())
                                if (result != null) onAuthenticated(result)
                                else info = "حساب ساخته شد. اگر تأیید ایمیل فعال است، ایمیلت را تأیید کن و سپس وارد شو."
                            } catch (e: Exception) {
                                error = e.message ?: "ارتباط با سرور برقرار نشد."
                            } finally {
                                busy = false
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(15.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Mint,
                    contentColor = Bg,
                    disabledContainerColor = Mint.copy(alpha = 0.45f)
                )
            ) {
                if (busy) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), color = Bg, strokeWidth = 2.dp)
                } else {
                    Text(if (mode == "ورود") "ورود به حساب" else "ایجاد حساب کاربری", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Rounded.Security, null, tint = Mint, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
                Text("ورود امن با حساب آریانت", color = Muted, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun Dashboard(
    modifier: Modifier = Modifier,
    onNavigate: (Int) -> Unit,
    userId: String,
    repository: LifeManagerRepository,
    familySpaceId: String?,
    onOpenFamily: () -> Unit,
    onOpenModule: (String) -> Unit
) {
    val accounts by repository.observeAccounts(userId, familySpaceId).collectAsState(initial = emptyList())
    val transactions by repository.observeTransactions(userId, familySpaceId).collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var quickText by remember { mutableStateOf("") }
    var quickStatus by remember { mutableStateOf<String?>(null) }
    var showAssetDetails by remember { mutableStateOf(false) }
    val today = LocalDate.now(ZoneId.of("Asia/Tehran"))
    val jalali = remember(today) { gregorianToJalali(today) }
    val currentMonthKey = "${jalali.year}-${jalali.month.toString().padStart(2, '0')}"
    val totalAssets = accounts.sumOf { account ->
        account.openingBalanceToman + transactions.filter { it.accountId == account.id }
            .sumOf { if (it.type == "income" || it.type == "transfer_in") it.amountToman else -it.amountToman }
    }
    val monthNames = listOf("فروردین","اردیبهشت","خرداد","تیر","مرداد","شهریور","مهر","آبان","آذر","دی","بهمن","اسفند")
    val weekNames = listOf("دوشنبه","سه‌شنبه","چهارشنبه","پنجشنبه","جمعه","شنبه","یکشنبه")
    val weekday = weekNames[today.dayOfWeek.value - 1]
    Column(
        modifier.fillMaxSize().background(Bg).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text("سلام، خوش آمدی 👋", color = Muted, fontSize = 12.sp)
                Text("داشبورد من", color = White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
            IconButton(onClick = onOpenFamily) { Icon(Icons.Rounded.Groups, "خانواده", tint = Mint) }
        }
        Row(Modifier.fillMaxWidth().background(Panel2, RoundedCornerShape(16.dp))
            .clickable { showAssetDetails = true }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Diamond, null, tint = Mint)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(if (familySpaceId == null) "دارایی کل من" else "دارایی کل خانواده", color = Muted, fontSize = 12.sp)
                Text("$totalAssets تومان", color = White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("تعداد حساب‌ها", color = Muted, fontSize = 11.sp)
                Text(accounts.size.toString().toPersianDigits(), color = Mint, fontWeight = FontWeight.Bold)
            }
        }
        AppUpdateCard()
        Text("دسترسی", color = White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        val shortcuts = listOf(
            Triple("امور مالی", Icons.Rounded.Wallet, 1),
            Triple("مدیریت کارها", Icons.Rounded.TaskAlt, 2),
            Triple("خودرو", Icons.Rounded.DirectionsCar, 4),
            Triple("اقساط", Icons.Rounded.Payments, 4),
            Triple("سلامت", Icons.Rounded.Favorite, 4),
            Triple("مناسبت‌ها", Icons.Rounded.CalendarMonth, 4),
            Triple("عادت‌ها", Icons.Rounded.CheckCircle, 4),
            Triple("اهداف", Icons.Rounded.Flag, 4)
        )
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            shortcuts.chunked(3).forEach { group ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    group.forEach { item ->
                        Column(
                            Modifier.weight(1f).height(66.dp).background(Panel, RoundedCornerShape(13.dp))
                                .clickable {
                                    if (item.first == "اقساط") onOpenModule("installments")
                                    else if (item.first == "خودرو") onOpenModule("vehicle")
                                    else if (item.first == "سلامت") onOpenModule("health")
                                    else if (item.first == "مناسبت‌ها") onOpenModule("events")
                                    else if (item.first == "عادت‌ها") onOpenModule("habits")
                                    else if (item.first == "اهداف") onOpenModule("goals")
                                    else onNavigate(item.third)
                                }.padding(7.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(item.second, null, tint = Mint, modifier = Modifier.size(22.dp))
                            Text(item.first, color = White, fontSize = 10.sp, textAlign = TextAlign.Center, maxLines = 1)
                        }
                    }
                    repeat(3 - group.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp))
                .clickable { onNavigate(2) }.padding(horizontal = 11.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.CalendarMonth, null, tint = Mint, modifier = Modifier.size(21.dp))
            Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text("تقویم من", color = White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                Text(
                    "${weekday}، ${jalali.day.toString().toPersianDigits()} ${monthNames[jalali.month - 1]} ${jalali.year.toString().toPersianDigits()}",
                    color = Mint, fontSize = 12.sp, fontWeight = FontWeight.Medium
                )
            }
            Text("مشاهده", color = Muted, fontSize = 10.sp)
            Icon(Icons.Rounded.ChevronLeft, null, tint = Muted, modifier = Modifier.size(17.dp))
        }
        Column(
            Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp)).padding(11.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.AutoAwesome, null, tint = Mint, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("ثبت سریع هزینه یا درآمد", color = White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                OutlinedTextField(
                    value = quickText,
                    onValueChange = { quickText = it; quickStatus = null },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = { Text("مثلاً ۳۰۰ هزار تومان بنزین زدم", fontSize = 11.sp) },
                    textStyle = LocalTextStyle.current.copy(fontSize = 12.sp)
                )
                IconButton(
                    enabled = quickText.isNotBlank(),
                    onClick = {
                        val normalized = quickText.map { ch ->
                            when (ch) {
                                in '۰'..'۹' -> ('0'.code + ch.code - '۰'.code).toChar()
                                in '٠'..'٩' -> ('0'.code + ch.code - '٠'.code).toChar()
                                else -> ch
                            }
                        }.joinToString("")
                        val match = Regex("""([0-9][0-9,]*)\s*(میلیارد|میلیون|هزار)?""").find(normalized)
                        val base = match?.groupValues?.getOrNull(1)?.replace(",", "")?.toLongOrNull()
                        val multiplier = when (match?.groupValues?.getOrNull(2)) {
                            "میلیارد" -> 1_000_000_000L
                            "میلیون" -> 1_000_000L
                            "هزار" -> 1_000L
                            else -> 1L
                        }
                        val amountValue = base?.takeIf { it > 0 && it <= Long.MAX_VALUE / multiplier }?.times(multiplier)
                        val account = accounts.firstOrNull()
                        if (amountValue == null) {
                            quickStatus = "مبلغ را واضح وارد کن؛ مثال: ۳۰۰ هزار تومان"
                        } else if (account == null) {
                            quickStatus = "ابتدا یک حساب بانکی یا نقدی بساز."
                        } else {
                            val incomeWords = listOf("حقوق", "درآمد", "واریز", "دریافت کردم", "فروختم")
                            val type = if (incomeWords.any { normalized.contains(it) }) "income" else "expense"
                            val category = when {
                                listOf("بنزین", "سوخت", "خودرو", "ماشین").any { normalized.contains(it) } -> "خودرو"
                                listOf("غذا", "رستوران", "خوراک").any { normalized.contains(it) } -> "خوراک و رستوران"
                                listOf("لباس", "پوشاک", "خرید").any { normalized.contains(it) } -> "خرید و پوشاک"
                                listOf("قبض", "اجاره", "مسکن").any { normalized.contains(it) } -> "مسکن و قبوض"
                                listOf("دارو", "درمان", "دکتر").any { normalized.contains(it) } -> "درمان و سلامت"
                                listOf("تاکسی", "اسنپ", "اتوبوس", "مترو").any { normalized.contains(it) } -> "حمل‌ونقل"
                                type == "income" -> "حقوق و درآمد"
                                else -> "سایر"
                            }
                            scope.launch {
                                repository.saveTransaction(
                                    TransactionEntity(
                                        userId = userId,
                                        accountId = account.id,
                                        categoryName = category,
                                        type = type,
                                        amountToman = amountValue,
                                        title = quickText.trim().take(100),
                                        note = "ثبت سریع",
                                        occurredAt = System.currentTimeMillis(),
                                        sharedSpaceId = account.sharedSpaceId
                                    )
                                )
                                quickStatus = "${if (type == "income") "درآمد" else "هزینه"} ${amountValue.toString().toPersianDigits()} تومان ثبت شد."
                                quickText = ""
                            }
                        }
                    }
                ) { Icon(Icons.Rounded.Send, "ثبت سریع", tint = Mint) }
            }
            quickStatus?.let { Text(it, color = Mint, fontSize = 10.sp) }
            Text("عبارت را بر اساس مبلغ و کلمات کلیدی دسته‌بندی می‌کند و در اولین حساب ثبت می‌کند.", color = Muted, fontSize = 9.sp)
        }
    }

    if (showAssetDetails) {
        AlertDialog(
            onDismissRequest = { showAssetDetails = false },
            title = { Text("موجودی حساب‌های من", color = White, fontWeight = FontWeight.Bold) },
            text = {
                if (accounts.isEmpty()) {
                    Text("هنوز حسابی ثبت نکرده‌ای.", color = Muted)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        LazyColumn(Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            items(accounts.size) { index ->
                                val account = accounts[index]
                                val balance = account.openingBalanceToman + transactions.filter { it.accountId == account.id }
                                    .sumOf { when (it.type) { "income", "transfer_in" -> it.amountToman; "expense", "transfer_out" -> -it.amountToman; else -> 0L } }
                                Row(
                                    Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp)).padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        if (account.accountType == "bank") Icons.Rounded.AccountBalance else Icons.Rounded.Wallet,
                                        null, tint = Mint
                                    )
                                    Spacer(Modifier.width(9.dp))
                                    Text(account.name, color = White, modifier = Modifier.weight(1f))
                                    Text("${balance} تومان", color = Mint, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        Divider(color = Muted.copy(alpha = 0.3f))
                        Text("جمع کل: ${totalAssets} تومان", color = White, fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAssetDetails = false }) { Text("بستن") } },
            containerColor = Panel
        )
    }
}

@Composable
private fun ShortcutCard(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {

    Column(
        modifier
            .background(Panel, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {

        Icon(
            icon,
            null,
            tint = Mint,
            modifier = Modifier.size(25.dp)
        )

        Spacer(Modifier.height(8.dp))

        Text(
            title,
            color = White,
            fontSize = 12.sp,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun Metric(
    title: String,
    value: String,
    color: Color
) {

    Column {

        Text(
            title,
            color = Muted,
            fontSize = 12.sp
        )

        Text(
            value,
            color = color,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp
        )
    }
}

@Composable
private fun SmallStat(
    title: String,
    value: String,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {

    Row(
        modifier
            .background(Panel, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {

        Icon(
            icon,
            null,
            tint = Mint
        )

        Spacer(Modifier.width(9.dp))

        Column {

            Text(
                value,
                color = White,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )

            Text(
                title,
                color = Muted,
                fontSize = 11.sp
            )
        }
    }
}


@Composable
private fun LifestyleScreen(userId: String, repository: LifeManagerRepository, module: String, onBack: () -> Unit) {
    val appContext = LocalContext.current.applicationContext
    val records by repository.observeLifestyleRecords(userId, module).collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    LaunchedEffect(records) {
        val now = System.currentTimeMillis()
        records.forEach { record ->
            val at = record.reminderAt
            if (at != null && at > now) {
                ir.behfar.lifemanager.data.local.LocalReminderScheduler.schedule(
                    appContext, record.id, record.title, record.details, at
                )
            } else {
                ir.behfar.lifemanager.data.local.LocalReminderScheduler.cancel(appContext, record.id)
            }
        }
    }
    val isVehicle = module == "vehicle"
    val isEvent = module == "events"
    val isHabit = module == "habits"
    val isGoal = module == "goals"
    val habitToday = LocalDate.now(ZoneId.of("Asia/Tehran"))
    fun habitPeriodKey(frequency: String): String = when (frequency) {
        "هفتگی" -> habitToday.with(java.time.DayOfWeek.MONDAY).toString()
        "ماهانه" -> java.time.YearMonth.from(habitToday).toString()
        else -> habitToday.toString()
    }
    fun habitPeriodLabel(frequency: String): String = when (frequency) {
        "هفتگی" -> "این هفته"
        "ماهانه" -> "این ماه"
        else -> "امروز"
    }
    val completedHabits = records.count { it.lastCompletedDateKey == habitPeriodKey(it.recordType) }
    val types = when {
        isVehicle -> listOf("خودرو و مشخصات", "کارکرد کیلومتر", "سوخت‌گیری", "هزینه خودرو", "سرویس دوره‌ای", "تعمیرات", "بیمه و مدارک")
        isEvent -> listOf("تولد", "سالگرد", "قرار ملاقات", "جلسه", "سفر", "مناسبت دیگر")
        isHabit -> listOf("روزانه", "هفتگی", "ماهانه")
        isGoal -> listOf("شخصی", "مالی", "سلامت", "آموزش", "سایر")
        else -> listOf("وزن و شاخص بدن", "ورزش و تمرین", "تغذیه و کالری", "آب مصرفی", "خواب", "دارو و مکمل", "آزمایش", "فشار خون و ضربان")
    }
    var selectedType by remember { mutableStateOf(types.first()) }
    var showEditor by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<LifestyleRecordEntity?>(null) }
    var deleting by remember { mutableStateOf<LifestyleRecordEntity?>(null) }
    var title by remember { mutableStateOf("") }
    var value by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf(if (isVehicle) "تومان" else if (isEvent) "" else if (isHabit) "بار" else if (isGoal) "واحد" else "کیلوگرم") }
    var targetValue by remember { mutableStateOf("") }
    var details by remember { mutableStateOf("") }
    var eventDateText by remember { mutableStateOf("") }
    var reminder by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    fun parseLifestyleJalaliDate(raw: String): LocalDate? = parseJalaliDateInput(raw)
    fun lifestyleJalaliText(timestamp: Long): String {
        val j = gregorianToJalali(Instant.ofEpochMilli(timestamp).atZone(ZoneId.of("Asia/Tehran")).toLocalDate())
        return "%04d-%02d-%02d".format(j.year, j.month, j.day)
    }
    fun openEditor(item: LifestyleRecordEntity?) {
        editing = item
        selectedType = item?.recordType ?: selectedType
        title = item?.title.orEmpty()
        value = item?.value?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }.orEmpty()
        unit = item?.unit ?: if (isVehicle) "تومان" else if (isEvent) "" else if (isHabit) "بار" else if (isGoal) "واحد" else "کیلوگرم"
        targetValue = item?.targetValue?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }.orEmpty()
        details = item?.details.orEmpty()
        eventDateText = item?.let { lifestyleJalaliText(it.eventAt) } ?: lifestyleJalaliText(System.currentTimeMillis())
        reminder = item?.reminderAt?.let { lifestyleJalaliText(it) }.orEmpty()
        error = null
        showEditor = true
    }
    val costTypes = listOf("هزینه خودرو", "سوخت‌گیری", "تعمیرات", "سرویس دوره‌ای")
    val totalCost = records.filter { it.recordType in costTypes }.sumOf { it.value ?: 0.0 }
    Column(Modifier.fillMaxSize().background(Bg).padding(horizontal = 15.dp, vertical = 10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, "بازگشت", tint = White) }
            Column(Modifier.weight(1f)) {
                Text(when { isVehicle -> "مدیریت خودرو"; isEvent -> "مناسبت‌ها و قرارها"; isHabit -> "پیگیری عادت‌ها"; isGoal -> "اهداف من"; else -> "سلامت من" }, color = White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Text(when { isVehicle -> "سوابق، هزینه‌ها و سرویس‌های خودرو"; isEvent -> "تولدها، سالگردها و قرارهای مهم"; isHabit -> "ثبت عادت‌ها و پیگیری انجام روزانه"; isGoal -> "هدف‌گذاری و ثبت میزان پیشرفت"; else -> "ثبت و پیگیری شاخص‌های سلامتی" }, color = Muted, fontSize = 11.sp)
            }
            IconButton(onClick = { openEditor(null) }) { Icon(Icons.Rounded.AddCircle, "افزودن", tint = Mint) }
        }
        Row(Modifier.fillMaxWidth().background(Panel2, RoundedCornerShape(13.dp)).padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(when { isVehicle -> "هزینه‌های ثبت‌شده خودرو"; isEvent -> "مناسبت‌های ثبت‌شده"; isHabit -> "عادت‌های تکمیل‌شده در دوره جاری"; isGoal -> "اهداف فعال"; else -> "ثبت‌های سلامت" }, color = Muted, fontSize = 11.sp)
                Text(when { isVehicle -> "${totalCost.toLong()} تومان"; isHabit -> "${completedHabits} از ${records.size} عادت"; else -> "${records.size} مورد ثبت‌شده" }, color = Mint, fontWeight = FontWeight.Bold, fontSize = 19.sp)
            }
            Text("${records.size} رکورد", color = White, fontSize = 12.sp)
        }
        Spacer(Modifier.height(10.dp))
        Text("دسته‌بندی‌ها", color = White, fontWeight = FontWeight.SemiBold)
        if (isVehicle || module == "health") {
            val categoryIcon: (String) -> ImageVector = { type ->
                when (type) {
                    "خودرو و مشخصات" -> Icons.Rounded.DirectionsCar
                    "کارکرد کیلومتر" -> Icons.Rounded.Speed
                    "سوخت‌گیری" -> Icons.Rounded.LocalGasStation
                    "هزینه خودرو" -> Icons.Rounded.Payments
                    "سرویس دوره‌ای" -> Icons.Rounded.Build
                    "تعمیرات" -> Icons.Rounded.Handyman
                    "بیمه و مدارک" -> Icons.Rounded.Folder
                    "وزن و شاخص بدن" -> Icons.Rounded.MonitorWeight
                    "ورزش و تمرین" -> Icons.Rounded.FitnessCenter
                    "تغذیه و کالری" -> Icons.Rounded.Restaurant
                    "آب مصرفی" -> Icons.Rounded.WaterDrop
                    "خواب" -> Icons.Rounded.Bedtime
                    "دارو و مکمل" -> Icons.Rounded.Medication
                    "آزمایش" -> Icons.Rounded.Science
                    else -> Icons.Rounded.Favorite
                }
            }
            types.chunked(3).forEach { group ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    group.forEach { type ->
                        val chosen = selectedType == type
                        Column(
                            Modifier.weight(1f)
                                .background(if (chosen) Panel2 else Panel, RoundedCornerShape(15.dp))
                                .clickable { selectedType = type }
                                .padding(vertical = 12.dp, horizontal = 5.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(categoryIcon(type), contentDescription = type, tint = if (chosen) Mint else Muted, modifier = Modifier.size(25.dp))
                            Text(type, color = if (chosen) Mint else White, fontSize = 10.sp, textAlign = TextAlign.Center, maxLines = 2)
                        }
                    }
                    repeat(3 - group.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        } else {
            androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                items(types.size) { i -> FilterChip(selected = selectedType == types[i], onClick = { selectedType = types[i] }, label = { Text(types[i], fontSize = 11.sp) }) }
            }
        }
        val visible = records.filter { it.recordType == selectedType }
        if (visible.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(when { isVehicle -> Icons.Rounded.DirectionsCar; isEvent -> Icons.Rounded.CalendarMonth; isHabit -> Icons.Rounded.CheckCircle; isGoal -> Icons.Rounded.Flag; else -> Icons.Rounded.FavoriteBorder }, null, tint = Muted, modifier = Modifier.size(42.dp))
                    Text("در این دسته هنوز اطلاعاتی ثبت نشده", color = Muted, fontSize = 12.sp)
                    TextButton(onClick = { openEditor(null) }) { Text("ثبت اولین مورد") }
                }
            }
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
                items(visible.size) { i ->
                    val item = visible[i]
                    Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(13.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(when { isVehicle -> Icons.Rounded.DirectionsCar; isEvent -> Icons.Rounded.CalendarMonth; isHabit -> Icons.Rounded.CheckCircle; isGoal -> Icons.Rounded.Flag; else -> Icons.Rounded.MonitorHeart }, null, tint = Mint, modifier = Modifier.size(25.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.title, color = White, fontWeight = FontWeight.SemiBold)
                            if (isGoal && item.targetValue != null) {
                                val progress = ((item.value ?: 0.0) / item.targetValue).toFloat().coerceIn(0f, 1f)
                                Text("پیشرفت: ${item.value ?: 0.0} از ${item.targetValue} ${item.unit}", color = Mint, fontSize = 12.sp)
                                Box(Modifier.fillMaxWidth().height(6.dp).background(Panel2, RoundedCornerShape(6.dp))) {
                                    Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(Mint, RoundedCornerShape(6.dp)))
                                }
                            } else if (item.value != null) Text(
                                if (isHabit) "هدف: ${item.value} ${item.unit} در هر دوره" else "${item.value} ${item.unit}",
                                color = Mint, fontSize = 12.sp
                            )
                            Text("${when { isEvent -> "تاریخ مناسبت"; isGoal -> "مهلت هدف"; isHabit -> "شروع عادت"; else -> "تاریخ" }}: ${lifestyleJalaliText(item.eventAt)}".toPersianDigits(), color = Muted, fontSize = 10.sp)
                            if (item.details.isNotBlank()) Text(item.details, color = Muted, fontSize = 11.sp, maxLines = 2)
                            if (item.reminderAt != null) Text("یادآوری: ${lifestyleJalaliText(item.reminderAt)}".toPersianDigits(), color = Blue, fontSize = 10.sp)
                        }
                        if (isHabit) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Checkbox(
                                    checked = item.lastCompletedDateKey == habitPeriodKey(item.recordType),
                                    onCheckedChange = { checked ->
                                        scope.launch {
                                            repository.saveLifestyleRecord(item.copy(lastCompletedDateKey = if (checked) habitPeriodKey(item.recordType) else null))
                                        }
                                    },
                                    colors = CheckboxDefaults.colors(checkedColor = Mint, uncheckedColor = Muted, checkmarkColor = Bg)
                                )
                                Text(habitPeriodLabel(item.recordType), color = Muted, fontSize = 9.sp)
                            }
                        }
                        IconButton(onClick = { openEditor(item) }) { Icon(Icons.Rounded.Edit, "ویرایش", tint = Blue) }
                        IconButton(onClick = { deleting = item }) { Icon(Icons.Rounded.DeleteOutline, "حذف", tint = Red) }
                    }
                }
            }
        }
    }
    if (showEditor) AlertDialog(
        onDismissRequest = { showEditor = false },
        title = { Text(if (editing == null) "ثبت اطلاعات" else "ویرایش اطلاعات", color = White) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.heightIn(max = 430.dp)) {
                item {
                    Text("نوع اطلاعات", color = Muted)
                    types.forEach { type -> FilterChip(selected = selectedType == type, onClick = { selectedType = type }, label = { Text(type, fontSize = 11.sp) }) }
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text(when { isVehicle -> "عنوان / مدل / نام خودرو"; isEvent -> "عنوان مناسبت یا قرار"; isHabit -> "نام عادت"; isGoal -> "عنوان هدف"; else -> "عنوان / شرح" }) }, singleLine = true)
                    if (!isEvent) {
                        OutlinedTextField(value = value, onValueChange = { value = it.filter { ch -> ch.isDigit() || ch == '.' } }, label = { Text(when { isHabit -> "تعداد دفعات هدف در هر دوره"; isGoal -> "میزان پیشرفت فعلی"; else -> "مقدار عددی (اختیاری)" }) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                        OutlinedTextField(value = unit, onValueChange = { unit = it }, label = { Text("واحد (مثلاً بار، تومان، کیلومتر)") }, singleLine = true)
                    }
                    if (isGoal) {
                        OutlinedTextField(value = targetValue, onValueChange = { targetValue = it.filter { ch -> ch.isDigit() || ch == '.' } }, label = { Text("مقدار هدف") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    }
                    OutlinedTextField(value = details, onValueChange = { details = it }, label = { Text("توضیحات / مشخصات / نتیجه") }, minLines = 2)
                    OutlinedTextField(value = eventDateText, onValueChange = { eventDateText = it.filter { ch -> ch.isDigit() || ch == '-' || ch == '/' } }, label = { Text(when { isEvent -> "تاریخ مناسبت (شمسی، سال-ماه-روز)"; isGoal -> "مهلت هدف (شمسی، سال-ماه-روز)"; isHabit -> "تاریخ شروع عادت (شمسی)"; else -> "تاریخ ثبت (شمسی، سال-ماه-روز)" }) }, singleLine = true)
                    OutlinedTextField(value = reminder, onValueChange = { reminder = it.filter { ch -> ch.isDigit() || ch == '-' || ch == '/' } }, label = { Text("تاریخ یادآوری شمسی (اختیاری)") }, singleLine = true)
                    error?.let { Text(it, color = Red, fontSize = 11.sp) }
                }
            }
        },
        confirmButton = { TextButton(onClick = {
            val parsed = value.toEnglishDigits().toDoubleOrNull()
            val parsedTarget = targetValue.toEnglishDigits().toDoubleOrNull()
            val eventDate = parseLifestyleJalaliDate(eventDateText)
            val reminderDate = reminder.takeIf { it.isNotBlank() }?.let(::parseLifestyleJalaliDate)
            val eventAt = eventDate?.atStartOfDay(ZoneId.of("Asia/Tehran"))?.toInstant()?.toEpochMilli()
            // Date-only reminders are delivered at 09:00 Tehran time, not midnight.
            val reminderAt = reminderDate?.atTime(9, 0)?.atZone(ZoneId.of("Asia/Tehran"))?.toInstant()?.toEpochMilli()
            if (title.isBlank()) error = "عنوان را وارد کن."
            else if (value.isNotBlank() && (parsed == null || parsed < 0)) error = "مقدار عددی معتبر وارد کن."
            else if (isGoal && (parsedTarget == null || parsedTarget <= 0)) error = "مقدار هدف باید بیشتر از صفر باشد."
            else if (isGoal && (parsed ?: 0.0) > (parsedTarget ?: 0.0)) error = "پیشرفت فعلی نمی‌تواند از مقدار هدف بیشتر باشد."
            else if (isHabit && (parsed == null || parsed <= 0)) error = "تعداد هدف باید بیشتر از صفر باشد."
            else if (eventAt == null) error = "تاریخ ثبت شمسی معتبر وارد کن."
            else if (reminder.isNotBlank() && reminderAt == null) error = "تاریخ یادآوری شمسی معتبر وارد کن."
            else scope.launch {
                val savedId = editing?.id ?: java.util.UUID.randomUUID().toString()
                repository.saveLifestyleRecord(LifestyleRecordEntity(
                    id = savedId, userId = userId,
                    module = module, recordType = selectedType, title = title.trim(), value = parsed,
                    unit = unit.trim(), details = details.trim(),
                    targetValue = if (isGoal) parsedTarget else editing?.targetValue,
                    lastCompletedDateKey = editing?.lastCompletedDateKey,
                    eventAt = eventAt, reminderAt = reminderAt
                ))
                if (reminderAt != null) {
                    ir.behfar.lifemanager.data.local.LocalReminderScheduler.schedule(
                        appContext, savedId, title.trim(), details.trim().ifBlank { if (isEvent) "زمان این مناسبت رسیده است." else "زمان یادآوری رسیده است." }, reminderAt
                    )
                } else {
                    ir.behfar.lifemanager.data.local.LocalReminderScheduler.cancel(appContext, savedId)
                }
                showEditor = false
            }
        }) { Text("ذخیره") } },
        dismissButton = { TextButton(onClick = { showEditor = false }) { Text("انصراف") } },
        containerColor = Panel
    )
    deleting?.let { item -> AlertDialog(
        onDismissRequest = { deleting = null }, title = { Text("حذف رکورد", color = White) },
        text = { Text("«${item.title}» حذف شود؟", color = White) },
        confirmButton = { TextButton(onClick = {
            ir.behfar.lifemanager.data.local.LocalReminderScheduler.cancel(appContext, item.id)
            scope.launch { repository.deleteLifestyleRecord(item) }
            deleting = null
        }) { Text("حذف", color = Red) } },
        dismissButton = { TextButton(onClick = { deleting = null }) { Text("انصراف") } }, containerColor = Panel
    ) }
}

@Composable
private fun ReportsScreen(userId: String, repository: LifeManagerRepository, familySpaceId: String?) {
    val transactions by repository.observeTransactions(userId, familySpaceId).collectAsState(initial = emptyList())
    val zone = ZoneId.of("Asia/Tehran")
    val currentMonth = java.time.YearMonth.now(zone)
    val monthNames = listOf("فروردین","اردیبهشت","خرداد","تیر","مرداد","شهریور","مهر","آبان","آذر","دی","بهمن","اسفند")
    fun monthTransactions(month: java.time.YearMonth) = transactions.filter { tx ->
        java.time.YearMonth.from(Instant.ofEpochMilli(tx.occurredAt).atZone(zone).toLocalDate()) == month
    }
    fun monthLabel(month: java.time.YearMonth): String {
        val jalali = gregorianToJalali(month.atDay(1))
        return "${monthNames[jalali.month - 1]} ${jalali.year.toString().toPersianDigits()}"
    }
    val current = monthTransactions(currentMonth)
    val income = current.filter { it.type == "income" }.sumOf { it.amountToman }
    val expense = current.filter { it.type == "expense" }.sumOf { it.amountToman }
    Column(Modifier.fillMaxSize().background(Bg).padding(horizontal = 16.dp, vertical = 14.dp)) {
        Text("گزارش عملکرد", color = White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
        Text(monthLabel(currentMonth), color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp, bottom = 12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f).background(Panel, RoundedCornerShape(14.dp)).padding(12.dp)) {
                Text("درآمد این ماه", color = Muted, fontSize = 11.sp)
                Text("${income} تومان", color = Mint, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
            Column(Modifier.weight(1f).background(Panel, RoundedCornerShape(14.dp)).padding(12.dp)) {
                Text("هزینه این ماه", color = Muted, fontSize = 11.sp)
                Text("${expense} تومان", color = Red, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
        Column(Modifier.fillMaxWidth().padding(top = 9.dp).background(Panel2, RoundedCornerShape(14.dp)).padding(13.dp)) {
            Text("مانده خالص ماه", color = Muted, fontSize = 12.sp)
            Text("${income - expense} تومان", color = if (income >= expense) Mint else Red, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("${current.count { it.type == "income" || it.type == "expense" }.toString().toPersianDigits()} تراکنش درآمد/هزینه ثبت‌شده", color = Muted, fontSize = 10.sp)
        }
        Text("شش ماه اخیر", color = White, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(6) { index ->
                val month = currentMonth.minusMonths((5 - index).toLong())
                val data = monthTransactions(month)
                val monthIncome = data.filter { it.type == "income" }.sumOf { it.amountToman }
                val monthExpense = data.filter { it.type == "expense" }.sumOf { it.amountToman }
                val maxMonthValue = maxOf(monthIncome, monthExpense, 1L)
                Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(monthLabel(month), color = White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("درآمد: ${monthIncome} تومان", color = Mint, fontSize = 11.sp)
                        Text("هزینه: ${monthExpense} تومان", color = Red, fontSize = 11.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("درآمد", color = Mint, fontSize = 9.sp, modifier = Modifier.width(34.dp))
                        Box(Modifier.weight(1f).height(7.dp).background(Panel2, RoundedCornerShape(6.dp))) {
                            Box(Modifier.fillMaxWidth((monthIncome.toFloat() / maxMonthValue.toFloat()).coerceIn(0f, 1f)).fillMaxHeight().background(Mint, RoundedCornerShape(6.dp)))
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("هزینه", color = Red, fontSize = 9.sp, modifier = Modifier.width(34.dp))
                        Box(Modifier.weight(1f).height(7.dp).background(Panel2, RoundedCornerShape(6.dp))) {
                            Box(Modifier.fillMaxWidth((monthExpense.toFloat() / maxMonthValue.toFloat()).coerceIn(0f, 1f)).fillMaxHeight().background(Red, RoundedCornerShape(6.dp)))
                        }
                    }
                    Text("خالص: ${monthIncome - monthExpense} تومان", color = Muted, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun TaskHubScreen(userId: String, repository: LifeManagerRepository, familySpaceId: String?) {
    Column(
        Modifier.fillMaxSize().background(Bg).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("یادداشت روزانه", color = White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        TaskCalendarScreen(
            userId = userId,
            repository = repository,
            familySpaceId = familySpaceId,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun TaskCalendarScreen(
    userId: String,
    repository: LifeManagerRepository,
    familySpaceId: String?,
    modifier: Modifier = Modifier
) {
    val dailyNotes by repository.observeDailyNotes(userId, familySpaceId).collectAsState(initial = emptyList())
    var selectedDate by remember { mutableStateOf(LocalDate.now()) }
    var noteContent by remember { mutableStateOf("") }
    var noteStatus by remember { mutableStateOf<String?>(null) }
    var isSharedNote by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val jalali = remember(selectedDate) { gregorianToJalali(selectedDate) }
    val monthNames = listOf("فروردین","اردیبهشت","خرداد","تیر","مرداد","شهریور","مهر","آبان","آذر","دی","بهمن","اسفند")
    val monthStart = remember(jalali.year,jalali.month) { jalaliToGregorian(jalali.year,jalali.month,1) }
    val offset = (monthStart.dayOfWeek.value + 1) % 7
    val leap = jalaliToGregorian(jalali.year+1,1,1).toEpochDay()-jalaliToGregorian(jalali.year,1,1).toEpochDay()==366L
    val length = when { jalali.month<=6 -> 31; jalali.month<=11 -> 30; leap -> 30; else -> 29 }
    val selectedNoteSpaceId: String? = if (isSharedNote) familySpaceId else null
    val selectedNote = dailyNotes.firstOrNull {
        it.dateKey == selectedDate.toString() && it.sharedSpaceId == selectedNoteSpaceId && !it.isDeleted
    }
    val noteDates = dailyNotes.filter { !it.isDeleted && (it.sharedSpaceId == null || it.sharedSpaceId == familySpaceId) }
        .map { it.dateKey }.toSet()

    LaunchedEffect(selectedDate, dailyNotes, isSharedNote) {
        noteContent = selectedNote?.content.orEmpty()
        noteStatus = null
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        // Compact calendar stays at the top; the note editor and its save button remain visible.
        Column(
            Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(15.dp)).padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { selectedDate = jalaliToGregorian(jalali.year,jalali.month,1).minusDays(1) },
                    modifier = Modifier.size(34.dp)
                ) { Icon(Icons.Rounded.ChevronRight,null,tint=Mint) }
                Text("${monthNames[jalali.month-1]} ${jalali.year.toString().toPersianDigits()}",color=White,fontWeight=FontWeight.Bold,fontSize=14.sp)
                IconButton(
                    onClick = { selectedDate = jalaliToGregorian(jalali.year,jalali.month,1).plusMonths(1) },
                    modifier = Modifier.size(34.dp)
                ) { Icon(Icons.Rounded.ChevronLeft,null,tint=Mint) }
            }
            Row(Modifier.fillMaxWidth()) {
                listOf("ش","ی","د","س","چ","پ","ج").forEach {
                    Text(it,Modifier.weight(1f),color=Muted,textAlign=TextAlign.Center,fontSize=10.sp)
                }
            }
            (List(offset){0}+(1..length).toList()).chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { day ->
                        Box(Modifier.weight(1f).height(31.dp),contentAlignment=Alignment.Center) {
                            if(day>0) {
                                val date=jalaliToGregorian(jalali.year,jalali.month,day)
                                val hasNote=date.toString() in noteDates
                                Column(
                                    Modifier.fillMaxWidth().padding(1.dp)
                                        .background(if(date==selectedDate) Mint.copy(alpha=.22f) else Color.Transparent,RoundedCornerShape(7.dp))
                                        .clickable { selectedDate=date; noteStatus=null },
                                    horizontalAlignment=Alignment.CenterHorizontally,
                                    verticalArrangement=Arrangement.Center
                                ) {
                                    Text(day.toString().toPersianDigits(),color=if(date==selectedDate) Mint else White,fontSize=12.sp)
                                    Box(Modifier.size(4.dp).background(if(hasNote) Blue else Color.Transparent,CircleShape))
                                }
                            }
                        }
                    }
                    repeat(7-week.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Text("نقطه آبی: روز دارای یادداشت",color=Muted,fontSize=9.sp)
        }

        // Daily note card is directly below the calendar; save is not hidden under the task list.
        Column(
            Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(13.dp)).padding(9.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("یادداشت روز", color=White, fontWeight=FontWeight.Bold, fontSize=14.sp)
                    Text(
                        "${jalali.day.toString().toPersianDigits()} ${monthNames[jalali.month-1]} ${jalali.year.toString().toPersianDigits()}",
                        color=Muted,
                        fontSize=10.sp
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(selected = !isSharedNote, onClick = { isSharedNote = false; noteStatus = null }, label = { Text("شخصی", fontSize = 11.sp) })
                FilterChip(selected = isSharedNote, onClick = { if (familySpaceId != null) { isSharedNote = true; noteStatus = null } }, enabled = familySpaceId != null, label = { Text("اشتراکی", fontSize = 11.sp) })
            }
            OutlinedTextField(
                value=noteContent,
                onValueChange={ noteContent=it; noteStatus=null },
                modifier=Modifier.fillMaxWidth(),
                minLines=2,
                maxLines=2,
                label={ Text("یادداشت این روز") },
                textStyle=LocalTextStyle.current.copy(fontSize=13.sp)
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
                noteStatus?.let { Text(it,color=Mint,fontSize=10.sp,modifier=Modifier.weight(1f)) }
                    ?: Spacer(Modifier.weight(1f))
                Button(
                    onClick={
                        scope.launch {
                            val old=selectedNote
                            repository.saveDailyNote(
                                DailyNoteEntity(
                                    id=old?.id ?: java.util.UUID.randomUUID().toString(),
                                    userId=old?.userId ?: userId,
                                    sharedSpaceId=selectedNoteSpaceId,
                                    dateKey=selectedDate.toString(),
                                    content=noteContent.trim()
                                )
                            )
                            noteStatus="یادداشت ذخیره شد"
                        }
                    },
                    enabled=noteContent.isNotBlank() && (!isSharedNote || familySpaceId!=null),
                    modifier=Modifier.height(40.dp),
                    contentPadding=PaddingValues(horizontal=18.dp, vertical=0.dp)
                ) { Text("ثبت یادداشت",fontSize=12.sp) }
            }
            Text(
                if (isSharedNote) "این یادداشت با اعضای فضای خانوادگی به اشتراک گذاشته می‌شود."
                else "این یادداشت فقط روی همین گوشی ذخیره می‌شود.",
                color=Muted,
                fontSize=9.sp
            )
        }

    }
}

private data class JalaliDate(val year: Int, val month: Int, val day: Int)

private fun gregorianToJalali(date: LocalDate): JalaliDate {
    val gy = date.year
    val gm = date.monthValue
    val gd = date.dayOfMonth
    val monthDays = intArrayOf(0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334)
    val gy2 = if (gm > 2) gy + 1 else gy
    var days = 355666 + 365 * gy + (gy2 + 3) / 4 - (gy2 + 99) / 100 + (gy2 + 399) / 400 + gd + monthDays[gm - 1]
    var jy = -1595 + 33 * (days / 12053)
    days %= 12053
    jy += 4 * (days / 1461)
    days %= 1461
    if (days > 365) {
        jy += (days - 1) / 365
        days = (days - 1) % 365
    }
    val jm = if (days < 186) 1 + days / 31 else 7 + (days - 186) / 30
    val jd = 1 + if (days < 186) days % 31 else (days - 186) % 30
    return JalaliDate(jy, jm, jd)
}

private fun jalaliToGregorian(year: Int, month: Int, day: Int): LocalDate {
    val jy = year + 1595
    var days = -355668 + 365 * jy + (jy / 33) * 8 + ((jy % 33 + 3) / 4) + day
    days += if (month < 7) (month - 1) * 31 else (month - 7) * 30 + 186
    var gy = 400 * (days / 146097)
    days %= 146097
    if (days > 36524) {
        gy += 100 * ((days - 1) / 36524)
        days = (days - 1) % 36524
        if (days >= 365) days++
    }
    gy += 4 * (days / 1461)
    days %= 1461
    if (days > 365) {
        gy += (days - 1) / 365
        days = (days - 1) % 365
    }
    val gd = days + 1
    val leap = gy % 4 == 0 && (gy % 100 != 0 || gy % 400 == 0)
    val monthLengths = intArrayOf(31, if (leap) 29 else 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)
    var gm = 1
    var remaining = gd
    while (gm <= 12 && remaining > monthLengths[gm - 1]) {
        remaining -= monthLengths[gm - 1]
        gm++
    }
    return LocalDate.of(gy, gm, remaining)
}

private fun String.toPersianDigits(): String {
    val digits = charArrayOf('۰','۱','۲','۳','۴','۵','۶','۷','۸','۹')
    return map { ch -> if (ch in '0'..'9') digits[ch - '0'] else ch }.joinToString("")
}

private fun String.toEnglishDigits(): String = map { ch ->
    when (ch) {
        in '۰'..'۹' -> ('0'.code + ch.code - '۰'.code).toChar()
        in '٠'..'٩' -> ('0'.code + ch.code - '٠'.code).toChar()
        else -> ch
    }
}.joinToString("")

private fun parseJalaliDateInput(raw: String): LocalDate? {
    val parts = raw.toEnglishDigits().replace('/', '-').split('-')
    if (parts.size != 3) return null
    val year = parts[0].toIntOrNull() ?: return null
    val month = parts[1].toIntOrNull() ?: return null
    val day = parts[2].toIntOrNull() ?: return null
    if (year !in 1300..1500 || month !in 1..12) return null
    val leap = jalaliToGregorian(year + 1, 1, 1).toEpochDay() -
        jalaliToGregorian(year, 1, 1).toEpochDay() == 366L
    val maxDay = when {
        month <= 6 -> 31
        month <= 11 -> 30
        leap -> 30
        else -> 29
    }
    if (day !in 1..maxDay) return null
    return runCatching { jalaliToGregorian(year, month, day) }.getOrNull()
}

@Composable
private fun FinanceScreen(userId: String, repository: LifeManagerRepository, familySpaceId: String?, onOpenAccounts: () -> Unit) {
    var active by remember { mutableStateOf<String?>(null) }
    if (active == null) {
        Column(Modifier.fillMaxSize().background(Bg).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("امور مالی", color = White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
            FinanceMenuItem("حساب‌های بانکی و نقدی", "مدیریت حساب‌ها و موجودی", onOpenAccounts)
            FinanceMenuItem("ثبت تراکنش", "ثبت درآمد و هزینه و مشاهده سوابق", { active = "transactions" })
            FinanceMenuItem("بودجه ماهانه", "تعریف و پیگیری سقف هزینه‌ها", { active = "budgets" })
            FinanceMenuItem("بدهی و طلب", "مدیریت مبالغ پرداختنی و دریافتنی", { active = "debts" })
            FinanceMenuItem("اقساط و وام", "ثبت اقساط و مانده پرداخت", { active = "installments" })
            FinanceMenuItem("پس‌انداز", "ثبت هدف‌ها و مبالغ پس‌انداز", { active = "savings" })
        }
    } else if (active == "transactions") {
        TransactionsScreen(userId, repository, familySpaceId) { active = null }
    } else {
        FinanceRecordsScreen(userId, repository, active!!, familySpaceId) { active = null }
    }
}

@Composable
private fun FinanceMenuItem(title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(15.dp)).clickable(onClick = onClick).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = White, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = Muted, fontSize = 12.sp)
        }
        Icon(Icons.Rounded.ChevronLeft, null, tint = Mint)
    }
}

@Composable
private fun TransactionsScreen(userId: String, repository: LifeManagerRepository, familySpaceId: String?, onBack: () -> Unit) {
    val accounts by repository.observeAccounts(userId, familySpaceId).collectAsState(initial = emptyList())
    val transactions by repository.observeTransactions(userId, familySpaceId).collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<TransactionEntity?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<TransactionEntity?>(null) }
    var title by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("expense") }
    var accountId by remember { mutableStateOf("") }
    var destinationAccountId by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("سایر") }
    var categoryExpanded by remember { mutableStateOf(false) }
    var occurredDateText by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val transactionCategories = listOf("خوراک و رستوران", "خرید و پوشاک", "مسکن و قبوض", "حمل‌ونقل", "خودرو", "درمان و سلامت", "تفریح", "آموزش", "حقوق و درآمد", "سایر")
    val tehranToday = LocalDate.now(ZoneId.of("Asia/Tehran"))
    fun parseTransactionDate(raw: String): LocalDate? = parseJalaliDateInput(raw)

    fun openEditor(item: TransactionEntity?) {
        editing = item
        title = item?.title.orEmpty()
        amount = item?.amountToman?.toString().orEmpty()
        note = item?.note.orEmpty()
        type = item?.type ?: "expense"
        accountId = item?.accountId ?: accounts.firstOrNull()?.id.orEmpty()
        destinationAccountId = item?.transferGroupId?.let { group -> transactions.firstOrNull { it.transferGroupId == group && it.type == "transfer_in" }?.accountId }.orEmpty()
        category = item?.categoryName ?: "سایر"
        categoryExpanded = false
        occurredDateText = item?.occurredAt?.let {
            val j = gregorianToJalali(Instant.ofEpochMilli(it).atZone(ZoneId.of("Asia/Tehran")).toLocalDate())
            "%04d-%02d-%02d".format(j.year, j.month, j.day)
        } ?: "%04d-%02d-%02d".format(gregorianToJalali(tehranToday).year, gregorianToJalali(tehranToday).month, gregorianToJalali(tehranToday).day)
        error = null
        showEditor = true
    }

    Column(Modifier.fillMaxSize().background(Bg).padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, "بازگشت", tint = White) }
            Text("ثبت تراکنش", color = White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { openEditor(null) }, enabled = accounts.isNotEmpty()) { Icon(Icons.Rounded.AddCircle, "تراکنش جدید", tint = Mint) }
        }
        if (accounts.isEmpty()) {
            Text("برای ثبت تراکنش ابتدا یک حساب نقدی یا بانکی بساز.", color = Muted)
            Button(onClick = onBack) { Text("بازگشت به امور مالی") }
        } else if (transactions.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("هنوز تراکنشی ثبت نشده است.", color = Muted) }
        } else {
            val visibleTransactions = transactions.filter { it.type != "transfer_in" }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
                items(visibleTransactions.size) { index ->
                    val item = visibleTransactions[index]
                    val accountName = accounts.firstOrNull { it.id == item.accountId }?.name ?: "حساب حذف‌شده"
                    val transferTargetName = item.transferGroupId?.let { group -> transactions.firstOrNull { it.transferGroupId == group && it.type == "transfer_in" }?.accountId }?.let { targetId -> accounts.firstOrNull { it.id == targetId }?.name }
                    Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(13.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (item.type == "income") Icons.Rounded.TrendingUp else if (item.type == "transfer_out") Icons.Rounded.SwapHoriz else Icons.Rounded.TrendingDown, null, tint = if (item.type == "income") Mint else if (item.type == "transfer_out") Blue else Red)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.title, color = White, fontWeight = FontWeight.SemiBold)
                            Text(if (item.type == "transfer_out") "$accountName ← انتقال به ${transferTargetName ?: "حساب دیگر"}" else accountName, color = Muted, fontSize = 11.sp)
                            Text(if (item.type == "transfer_out") "انتقال بین حساب‌ها" else item.categoryName, color = Blue, fontSize = 11.sp)
                            Text(Instant.ofEpochMilli(item.occurredAt).atZone(ZoneId.of("Asia/Tehran")).toLocalDate().let { d -> val j = gregorianToJalali(d); "%04d/%02d/%02d".format(j.year,j.month,j.day) }, color = Muted, fontSize = 10.sp)
                            if (item.note.isNotBlank()) Text(item.note, color = Muted, fontSize = 11.sp)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("${item.amountToman} تومان", color = if (item.type == "income") Mint else if (item.type == "transfer_out") Blue else Red, fontWeight = FontWeight.Bold)
                            Row {
                                if (item.type != "transfer_out") IconButton(onClick = { openEditor(item) }) { Icon(Icons.Rounded.Edit, "ویرایش", tint = Blue) }
                                IconButton(onClick = { deleting = item }) { Icon(Icons.Rounded.DeleteOutline, "حذف", tint = Red) }
                            }
                        }
                    }
                }
            }
        }
    }
    if (showEditor) AlertDialog(
        onDismissRequest = { showEditor = false },
        title = { Text(if (editing == null) "تراکنش جدید" else "ویرایش تراکنش", color = White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = type == "expense", onClick = { type = "expense" }, label = { Text("هزینه") })
                    FilterChip(selected = type == "income", onClick = { type = "income" }, label = { Text("درآمد") })
                    FilterChip(selected = type == "transfer_out", onClick = { type = "transfer_out" }, label = { Text("انتقال") })
                }
                Text(if (type == "transfer_out") "حساب مبدأ" else "حساب", color = Muted)
                accounts.forEach { acc -> FilterChip(selected = accountId == acc.id, onClick = { accountId = acc.id }, label = { Text(acc.name) }) }
                if (type == "transfer_out") {
                    Text("حساب مقصد", color = Muted)
                    accounts.filter { it.id != accountId }.forEach { acc ->
                        FilterChip(selected = destinationAccountId == acc.id, onClick = { destinationAccountId = acc.id }, label = { Text(acc.name) })
                    }
                } else Box {
                    TextButton(onClick = { categoryExpanded = true }) { Text("دسته‌بندی: $category") }
                    DropdownMenu(expanded = categoryExpanded, onDismissRequest = { categoryExpanded = false }) {
                        transactionCategories.forEach { item ->
                            DropdownMenuItem(
                                text = { Text(item) },
                                onClick = { category = item; categoryExpanded = false }
                            )
                        }
                    }
                }
                OutlinedTextField(value = occurredDateText, onValueChange = { occurredDateText = it.filter { ch -> ch.isDigit() || ch == '-' || ch == '/' } }, label = { Text("تاریخ تراکنش شمسی (سال-ماه-روز)") }, placeholder = { Text("۱۴۰۵-۱۰-۰۸") }, singleLine = true)
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("عنوان") }, singleLine = true)
                OutlinedTextField(value = amount, onValueChange = { amount = it.filter(Char::isDigit) }, label = { Text("مبلغ به تومان") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("توضیحات") })
                error?.let { Text(it, color = Red, fontSize = 12.sp) }
            }
        },
        confirmButton = { TextButton(onClick = {
            val value = amount.toLongOrNull()
            val transactionDate = parseTransactionDate(occurredDateText)
            if (title.isBlank()) error = "عنوان تراکنش را وارد کن."
            else if (value == null || value <= 0) error = "مبلغ باید بیشتر از صفر باشد."
            else if (accountId.isBlank()) error = "یک حساب انتخاب کن."
            else if (type == "transfer_out" && (destinationAccountId.isBlank() || destinationAccountId == accountId)) error = "حساب مقصد را متفاوت از مبدأ انتخاب کن."
            else if (type == "transfer_out" && accounts.firstOrNull { it.id == destinationAccountId }?.sharedSpaceId != accounts.firstOrNull { it.id == accountId }?.sharedSpaceId) error = "حساب مبدأ و مقصد باید در یک فضای شخصی یا خانوادگی باشند."
            else if (transactionDate == null) error = "تاریخ شمسی معتبر وارد کن."
            else scope.launch {
                val old = editing
                val occurredAt = transactionDate.atStartOfDay(ZoneId.of("Asia/Tehran")).toInstant().toEpochMilli()
                if (type == "transfer_out") {
                    val groupId = java.util.UUID.randomUUID().toString()
                    val sharedSpace = accounts.firstOrNull { it.id == accountId }?.sharedSpaceId
                    val commonTitle = title.trim().ifBlank { "انتقال وجه" }
                    val outgoing = TransactionEntity(
                        id = java.util.UUID.randomUUID().toString(), userId = userId, accountId = accountId,
                        categoryName = "انتقال وجه", transferGroupId = groupId, type = "transfer_out", amountToman = value,
                        title = commonTitle, note = note.trim(), occurredAt = occurredAt, sharedSpaceId = sharedSpace
                    )
                    val incoming = TransactionEntity(
                        id = java.util.UUID.randomUUID().toString(), userId = userId, accountId = destinationAccountId,
                        categoryName = "انتقال وجه", transferGroupId = groupId, type = "transfer_in", amountToman = value,
                        title = commonTitle, note = note.trim(), occurredAt = occurredAt, sharedSpaceId = sharedSpace
                    )
                    repository.saveTransfer(outgoing, incoming)
                    // Remove the original single-leg transaction when converting it to a transfer.
                    if (old != null) repository.deleteTransaction(old)
                } else {
                    repository.saveTransaction(TransactionEntity(
                        id = old?.id ?: java.util.UUID.randomUUID().toString(),
                        userId = old?.userId ?: userId, accountId = accountId, categoryId = old?.categoryId, categoryName = category, type = type, amountToman = value,
                        title = title.trim(), note = note.trim(), occurredAt = occurredAt,
                        sharedSpaceId = accounts.firstOrNull { it.id == accountId }?.sharedSpaceId
                    ))
                }
                showEditor = false
            }
        }) { Text("ذخیره") } },
        dismissButton = { TextButton(onClick = { showEditor = false }) { Text("انصراف") } },
        containerColor = Panel
    )
    deleting?.let { item -> AlertDialog(
        onDismissRequest = { deleting = null }, title = { Text("حذف تراکنش", color = White) },
        text = { Text("«${item.title}» حذف شود؟", color = White) },
        confirmButton = { TextButton(onClick = { scope.launch { repository.deleteTransaction(item) }; deleting = null }) { Text("حذف", color = Red) } },
        dismissButton = { TextButton(onClick = { deleting = null }) { Text("انصراف") } }, containerColor = Panel
    ) }
}

@Composable
private fun FinanceRecordsScreen(userId: String, repository: LifeManagerRepository, recordType: String, familySpaceId: String?, onBack: () -> Unit) {
    val records by repository.observeFinanceRecords(userId, recordType, familySpaceId).collectAsState(initial = emptyList())
    val transactions by repository.observeTransactions(userId, familySpaceId).collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var showEditor by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<FinanceRecordEntity?>(null) }
    var deleting by remember { mutableStateOf<FinanceRecordEntity?>(null) }
    var title by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var details by remember { mutableStateOf("") }
    var dueDateText by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val isInstallments = recordType == "installments"
    val heading = when(recordType) { "budgets" -> "بودجه ماهانه"; "debts" -> "بدهی و طلب"; "installments" -> "اقساط و وام"; else -> "پس‌انداز" }
    val amountLabel = when(recordType) { "budgets" -> "سقف بودجه (تومان)"; "debts" -> "مبلغ بدهی یا طلب (تومان)"; "installments" -> "مبلغ هر قسط (تومان)"; else -> "مبلغ پس‌انداز (تومان)" }
    val today = LocalDate.now(ZoneId.of("Asia/Tehran"))
    // A payment is marked for the current Tehran calendar month only.
    // Comparing month keys automatically resets the visible checkbox next month.
    val currentPaidMonthKey = "%04d-%02d".format(today.year, today.monthValue)
    val monthStart = today.withDayOfMonth(1).atStartOfDay(ZoneId.of("Asia/Tehran")).toInstant().toEpochMilli()
    val nextMonthStart = today.withDayOfMonth(1).plusMonths(1).atStartOfDay(ZoneId.of("Asia/Tehran")).toInstant().toEpochMilli()
    val currentMonthExpense = transactions.filter {
        it.type == "expense" && it.occurredAt >= monthStart && it.occurredAt < nextMonthStart
    }.sumOf { it.amountToman }
    val totalBudget = records.sumOf { it.amountToman }
    val budgetProgress = if (totalBudget > 0) (currentMonthExpense.toFloat() / totalBudget.toFloat()).coerceIn(0f, 1f) else 0f
    fun open(item: FinanceRecordEntity?) {
        editing = item
        title = item?.title.orEmpty()
        amount = item?.amountToman?.toString().orEmpty()
        details = item?.details.orEmpty()
        dueDateText = item?.dueAt?.let {
            val j = gregorianToJalali(Instant.ofEpochMilli(it).atZone(ZoneId.of("Asia/Tehran")).toLocalDate())
            "%04d-%02d-%02d".format(j.year, j.month, j.day)
        }.orEmpty()
        error = null
        showEditor = true
    }
    fun parseJalaliDate(raw: String): LocalDate? = parseJalaliDateInput(raw)
    fun jalaliLabel(date: LocalDate): String {
        val j = gregorianToJalali(date)
        return "${j.day.toString().toPersianDigits()} ${listOf("فروردین","اردیبهشت","خرداد","تیر","مرداد","شهریور","مهر","آبان","آذر","دی","بهمن","اسفند")[j.month - 1]} ${j.year.toString().toPersianDigits()}"
    }
    Column(Modifier.fillMaxSize().background(Bg).padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, "بازگشت", tint = White) }
            Text(heading, color = White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (isInstallments) {
                Button(
                    onClick = { open(null) },
                    modifier = Modifier.height(42.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Bg)
                ) {
                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("افزودن قسط", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                IconButton(onClick = { open(null) }) { Icon(Icons.Rounded.AddCircle, "افزودن", tint = Mint) }
            }
        }
        if (recordType == "budgets") {
            Column(
                Modifier.fillMaxWidth().background(Panel2, RoundedCornerShape(13.dp)).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("وضعیت بودجه این ماه", color = White, fontWeight = FontWeight.Bold)
                Text("هزینه ثبت‌شده: ${currentMonthExpense} تومان", color = Muted, fontSize = 12.sp)
                Text("مجموع سقف بودجه: ${totalBudget} تومان", color = Mint, fontSize = 12.sp)
                if (totalBudget > 0) {
                    LinearProgressIndicator(
                        progress = { budgetProgress },
                        modifier = Modifier.fillMaxWidth(),
                        color = if (currentMonthExpense > totalBudget) Red else Mint,
                        trackColor = Panel
                    )
                    val remaining = totalBudget - currentMonthExpense
                    Text(
                        if (remaining >= 0) "مانده بودجه: ${remaining} تومان"
                        else "عبور از بودجه: ${kotlin.math.abs(remaining)} تومان",
                        color = if (remaining >= 0) Mint else Red,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                } else {
                    Text("برای مشاهده میزان مصرف، ابتدا سقف بودجه را ثبت کن.", color = Muted, fontSize = 11.sp)
                }
            }
        } else if (records.isNotEmpty()) {
            Text(
                if (isInstallments) "مجموع اقساط ثبت‌شده: ${records.sumOf { it.amountToman }} تومان"
                else "جمع ثبت‌شده: ${records.sumOf { it.amountToman }} تومان",
                color = Mint, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 8.dp)
            )
        }
        if (records.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    if (isInstallments) "هنوز قسطی ثبت نکرده‌ای. برای ثبت قسط جدید، دکمه افزودن قسط را بالای صفحه بزن."
                    else "هنوز موردی ثبت نشده است.",
                    color = Muted, textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                items(records.size) { index ->
                    val item = records[index]
                    val dueDate = item.dueAt?.let {
                        Instant.ofEpochMilli(it).atZone(ZoneId.of("Asia/Tehran")).toLocalDate()
                    }
                    val daysLeft = dueDate?.let { java.time.temporal.ChronoUnit.DAYS.between(today, it) }
                    Row(
                        Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(13.dp)).padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(item.title, color = White, fontWeight = FontWeight.SemiBold)
                            Text("${item.amountToman} تومان", color = Mint)
                            if (isInstallments) {
                                Text(
                                    dueDate?.let { "سررسید: ${jalaliLabel(it)}" } ?: "تاریخ سررسید ثبت نشده",
                                    color = Blue, fontSize = 11.sp
                                )
                                Text(
                                    when {
                                        daysLeft == null -> "برای محاسبه زمان باقی‌مانده، تاریخ سررسید را وارد کن"
                                        daysLeft > 0 -> "${daysLeft.toString().toPersianDigits()} روز مانده"
                                        daysLeft == 0L -> "امروز موعد پرداخت است"
                                        else -> "${kotlin.math.abs(daysLeft).toString().toPersianDigits()} روز از سررسید گذشته"
                                    },
                                    color = when {
                                        daysLeft == null -> Muted
                                        daysLeft < 0 -> Red
                                        daysLeft == 0L -> Blue
                                        else -> Mint
                                    },
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            if (item.details.isNotBlank()) Text(item.details, color = Muted, fontSize = 11.sp)
                        }
                        if (isInstallments) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Checkbox(
                                    checked = item.paidMonthKey == currentPaidMonthKey,
                                    onCheckedChange = { checked ->
                                        scope.launch {
                                            repository.saveFinanceRecord(
                                                item.copy(paidMonthKey = if (checked) currentPaidMonthKey else null)
                                            )
                                        }
                                    },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = Mint,
                                        uncheckedColor = Muted,
                                        checkmarkColor = Bg
                                    )
                                )
                                Text("پرداخت این ماه", color = Muted, fontSize = 9.sp)
                            }
                        }
                        IconButton(onClick = { open(item) }) { Icon(Icons.Rounded.Edit, "ویرایش", tint = Blue) }
                        IconButton(onClick = { deleting = item }) { Icon(Icons.Rounded.DeleteOutline, "حذف", tint = Red) }
                    }
                }
            }
        }
    }
    if (showEditor) AlertDialog(
        onDismissRequest = { showEditor = false },
        title = { Text(if (editing == null) "افزودن مورد" else "ویرایش مورد", color = White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text(if (isInstallments) "نام قسط / وام" else "عنوان") }, singleLine = true)
                OutlinedTextField(value = amount, onValueChange = { amount = it.filter(Char::isDigit) }, label = { Text(amountLabel) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                if (isInstallments) {
                    OutlinedTextField(
                        value = dueDateText,
                        onValueChange = { dueDateText = it.filter { ch -> ch.isDigit() || ch == '-' || ch == '/' } },
                        label = { Text("تاریخ سررسید شمسی (مثلاً ۱۴۰۵-۱۰-۱۵)") },
                        supportingText = { Text("تعداد روزهای باقی‌مانده بر اساس این تاریخ محاسبه می‌شود.") },
                        singleLine = true
                    )
                }
                OutlinedTextField(value = details, onValueChange = { details = it }, label = { Text("توضیحات") })
                error?.let { Text(it, color = Red, fontSize = 12.sp) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val value = amount.toLongOrNull()
                val dueDate = if (isInstallments && dueDateText.isNotBlank()) parseJalaliDate(dueDateText) else null
                if (title.isBlank()) error = "عنوان را وارد کن."
                else if (value == null || value <= 0) error = "مبلغ معتبر وارد کن."
                else if (isInstallments && dueDate == null) error = "تاریخ سررسید شمسی معتبر وارد کن."
                else scope.launch {
                    repository.saveFinanceRecord(FinanceRecordEntity(
                        id = editing?.id ?: java.util.UUID.randomUUID().toString(),
                        userId = editing?.userId ?: userId,
                        recordType = recordType,
                        title = title.trim(),
                        amountToman = value,
                        details = details.trim(),
                        dueAt = if (isInstallments) dueDate?.atStartOfDay(ZoneId.of("Asia/Tehran"))?.toInstant()?.toEpochMilli() else editing?.dueAt,
                        paidMonthKey = editing?.paidMonthKey,
                        sharedSpaceId = editing?.sharedSpaceId ?: familySpaceId
                    ))
                    showEditor = false
                }
            }) { Text("ذخیره") }
        },
        dismissButton = { TextButton(onClick = { showEditor = false }) { Text("انصراف") } },
        containerColor = Panel
    )
    deleting?.let { item ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("حذف مورد", color = White) },
            text = { Text("«${item.title}» حذف شود؟", color = White) },
            confirmButton = { TextButton(onClick = { scope.launch { repository.deleteFinanceRecord(item) }; deleting = null }) { Text("حذف", color = Red) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("انصراف") } },
            containerColor = Panel
        )
    }
}

@Composable
private fun AccountsScreen(userId: String, repository: LifeManagerRepository, familySpaceId: String?, onBack: () -> Unit) {
    val accounts by repository.observeAccounts(userId, familySpaceId).collectAsState(initial = emptyList())
    val transactions by repository.observeTransactions(userId, familySpaceId).collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var showEditor by remember { mutableStateOf(false) }
    var editingAccount by remember { mutableStateOf<AccountEntity?>(null) }
    var detailsAccount by remember { mutableStateOf<AccountEntity?>(null) }
    var deletingAccount by remember { mutableStateOf<AccountEntity?>(null) }
    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("cash") }
    var balance by remember { mutableStateOf("0") }
    var note by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    fun openEditor(account: AccountEntity?) {
        editingAccount = account
        name = account?.name.orEmpty()
        type = account?.accountType ?: "cash"
        balance = (account?.openingBalanceToman ?: 0L).toString()
        note = account?.note.orEmpty()
        error = null
        showEditor = true
    }

    Column(Modifier.fillMaxSize().background(Bg).padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, "بازگشت", tint = White) }
            Text(if (familySpaceId == null) "حساب‌های من" else "حساب‌های خانواده", color = White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { openEditor(null) }) { Icon(Icons.Rounded.AddCircle, "افزودن حساب", tint = Mint) }
        }
        // Ignore orphaned transactions whose account was deleted or is no longer visible.
        val visibleAccountIds = accounts.map { it.id }.toSet()
        val validTransactions = transactions.filter { it.accountId in visibleAccountIds }
        val total = accounts.sumOf { it.openingBalanceToman } + validTransactions.sumOf { when (it.type) { "income", "transfer_in" -> it.amountToman; "expense", "transfer_out" -> -it.amountToman; else -> 0L } }
        Column(Modifier.fillMaxWidth().background(Panel2, RoundedCornerShape(18.dp)).padding(18.dp)) {
            Text("دارایی کل با احتساب درآمد و هزینه", color = Muted, fontSize = 13.sp)
            Text("$total تومان", color = White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        if (accounts.isEmpty()) {
            Column(Modifier.fillMaxWidth().weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Icon(Icons.Rounded.AccountBalanceWallet, null, tint = Muted, modifier = Modifier.size(48.dp))
                Text("هنوز حسابی ثبت نکرده‌ای.", color = Muted)
                Button(onClick = { openEditor(null) }, colors = ButtonDefaults.buttonColors(containerColor = Mint)) { Text("افزودن اولین حساب", color = Bg) }
            }
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(accounts.size) { index ->
                    val account = accounts[index]
                    val accountTransactions = transactions.filter { it.accountId == account.id }
                    val currentBalance = account.openingBalanceToman + accountTransactions.sumOf { when (it.type) { "income", "transfer_in" -> it.amountToman; "expense", "transfer_out" -> -it.amountToman; else -> 0L } }
                    Row(
                        Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(15.dp))
                            .clickable { detailsAccount = account }.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(if (account.accountType == "bank") Icons.Rounded.AccountBalance else Icons.Rounded.Wallet, null, tint = Mint, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(account.name, color = White, fontWeight = FontWeight.SemiBold)
                            Text(if (account.accountType == "bank") "حساب بانکی" else "نقدی", color = Muted, fontSize = 12.sp)
                            if (account.note.isNotBlank()) Text(account.note, color = Muted, fontSize = 11.sp, maxLines = 1)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("$currentBalance تومان", color = Mint, fontWeight = FontWeight.Bold)
                            Row {
                                IconButton(onClick = { openEditor(account) }) {
                                    Icon(Icons.Rounded.Edit, "ویرایش حساب", tint = Blue)
                                }
                                IconButton(onClick = { deletingAccount = account }) {
                                    Icon(Icons.Rounded.DeleteOutline, "حذف حساب", tint = Red)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditor) {
        AlertDialog(
            onDismissRequest = { showEditor = false },
            title = { Text(if (editingAccount == null) "افزودن حساب" else "ویرایش حساب", color = White) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("نام حساب") }, singleLine = true)
                    Text("نوع حساب", color = Muted)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = type == "cash", onClick = { type = "cash" }, label = { Text("نقدی") })
                        FilterChip(selected = type == "bank", onClick = { type = "bank" }, label = { Text("بانکی") })
                    }
                    OutlinedTextField(value = balance, onValueChange = { balance = it.filter { ch -> ch.isDigit() || ch == ',' } }, label = { Text("موجودی اولیه (تومان)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("توضیحات (اختیاری)") })
                    error?.let { Text(it, color = Red, fontSize = 12.sp) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val amount = balance.replace(",", "").toLongOrNull()
                    if (name.isBlank()) error = "نام حساب را وارد کن."
                    else if (amount == null || amount < 0) error = "موجودی معتبر وارد کن."
                    else scope.launch {
                        val existing = editingAccount
                        val account = if (existing == null) {
                            AccountEntity(userId = userId, name = name.trim(), accountType = type, openingBalanceToman = amount, note = note.trim(), sharedSpaceId = familySpaceId)
                        } else {
                            existing.copy(name = name.trim(), accountType = type, openingBalanceToman = amount, note = note.trim())
                        }
                        repository.saveAccount(account)
                        showEditor = false
                    }
                }) { Text("ذخیره تغییرات") }
            },
            dismissButton = { TextButton(onClick = { showEditor = false }) { Text("انصراف") } },
            containerColor = Panel, titleContentColor = White, textContentColor = White
        )
    }

    detailsAccount?.let { account ->
        AlertDialog(
            onDismissRequest = { detailsAccount = null },
            title = { Text("جزئیات حساب", color = White) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(account.name, color = White, fontWeight = FontWeight.Bold)
                    Text("نوع: ${if (account.accountType == "bank") "بانکی" else "نقدی"}", color = Muted)
                    val currentBalance = account.openingBalanceToman + transactions
                        .filter { it.accountId == account.id }
                        .sumOf { when (it.type) {
                            "income", "transfer_in" -> it.amountToman
                            "expense", "transfer_out" -> -it.amountToman
                            else -> 0L
                        } }
                    Text("موجودی اولیه: ${account.openingBalanceToman} تومان", color = Muted)
                    Text("موجودی فعلی: ${currentBalance} تومان", color = Mint, fontWeight = FontWeight.Bold)
                    Text("تعداد تراکنش‌ها: ${transactions.count { it.accountId == account.id }}", color = Muted)
                    if (account.note.isNotBlank()) Text("توضیحات: ${account.note}", color = Muted)
                }
            },
            confirmButton = {
                TextButton(onClick = { detailsAccount = null; openEditor(account) }) { Text("ویرایش") }
            },
            dismissButton = { TextButton(onClick = { detailsAccount = null }) { Text("بستن") } },
            containerColor = Panel, titleContentColor = White, textContentColor = White
        )
    }

    deletingAccount?.let { account ->
        AlertDialog(
            onDismissRequest = { deletingAccount = null },
            title = { Text("حذف حساب", color = White) },
            text = { Text("آیا از حذف حساب «${account.name}» مطمئنی؟ این حساب از فهرست خارج می‌شود.", color = White) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { repository.deleteAccount(account) }
                    deletingAccount = null
                }) { Text("حذف", color = Red) }
            },
            dismissButton = { TextButton(onClick = { deletingAccount = null }) { Text("انصراف") } },
            containerColor = Panel, titleContentColor = White, textContentColor = White
        )
    }
}
