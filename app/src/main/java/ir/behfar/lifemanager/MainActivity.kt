package ir.behfar.lifemanager

import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import ir.behfar.lifemanager.data.remote.ArianetAuthClient
import ir.behfar.lifemanager.data.remote.ArianetSession
import ir.behfar.lifemanager.data.remote.SyncScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalLayoutDirection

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
        SyncScheduler.schedulePeriodic(this)
        SyncScheduler.enqueueNow(this)
        setContent {
            val sessionStore = ir.behfar.lifemanager.data.local.SessionStore(this)
            val savedSession = sessionStore.load()
            LifeManagerApp(
                initialSession = savedSession,
                persistSession = { session -> sessionStore.save(session) },
                authenticate = { email, password, isSignUp, displayName ->
                    withContext(Dispatchers.IO) {
                        val client = ArianetAuthClient()
                        if (isSignUp) client.signUp(email, password, displayName)
                        else client.signInWithPassword(email, password)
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
    Tab("گزارش", Icons.Rounded.BarChart),
    Tab("بیشتر", Icons.Rounded.GridView)
)

@Composable
fun LifeManagerApp(
    initialSession: ArianetSession?,
    persistSession: (ArianetSession) -> Unit,
    authenticate: suspend (String, String, Boolean, String) -> ArianetSession?
) {

    var selected by remember { mutableIntStateOf(0) }
    var session by remember { mutableStateOf(initialSession) }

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
            LocalLayoutDirection provides LayoutDirection.Rtl
        ) {

            if (session == null) {

                AuthScreen(
                    authenticate = authenticate,
                    onAuthenticated = {
                        session = it
                        persistSession(it)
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

                    when (selected) {

                        0 -> Dashboard(
                            modifier = Modifier.padding(padding),
                            onNavigate = { selected = it }
                        )

                        1 -> SectionScreen(
                            "امور مالی",
                            listOf(
                                "ثبت تراکنش",
                                "حساب‌های بانکی و نقدی",
                                "بودجه ماهانه",
                                "بدهی و طلب",
                                "اقساط و وام",
                                "پس‌انداز"
                            )
                        )

                        2 -> SectionScreen(
                            "مدیریت کارها",
                            listOf(
                                "کارهای امروز",
                                "کارهای آینده",
                                "کارهای انجام‌شده",
                                "افزودن کار"
                            )
                        )

                        3 -> SectionScreen(
                            "گزارش عملکرد",
                            listOf(
                                "گزارش مالی ماه جاری",
                                "درآمد و هزینه شش ماه اخیر",
                                "تحلیل بودجه"
                            )
                        )

                        else -> SectionScreen(
                            "امکانات LifeManager",
                            listOf(
                                "عادت‌ها",
                                "مدیریت خودرو",
                                "مناسبت‌ها و قرارها",
                                "اهداف",
                                "یادآوری‌ها",
                                "دستیار سریع",
                                "تنظیمات حساب"
                            )
                        )
                    }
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
        Modifier.fillMaxSize().background(Bg).padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                Modifier.size(76.dp).background(Panel2, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.AutoAwesome, null, tint = Mint, modifier = Modifier.size(38.dp))
            }

            Text("LifeManager", color = White, fontSize = 29.sp, fontWeight = FontWeight.Bold)
            Text("مدیریت هوشمند زندگی و امور مالی", color = Muted)

            Row(
                Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp)).padding(4.dp)
            ) {
                listOf("ورود", "ثبت‌نام").forEach { option ->
                    Box(
                        Modifier.weight(1f)
                            .background(if (mode == option) Panel2 else Color.Transparent, RoundedCornerShape(10.dp))
                            .clickable {
                                mode = option
                                error = null
                                info = null
                            }.padding(12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(option, color = if (mode == option) Mint else Muted, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            if (mode == "ثبت‌نام") {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("نام نمایشی") }, modifier = Modifier.fillMaxWidth(), singleLine = true
                )
            }

            OutlinedTextField(
                value = identity, onValueChange = { identity = it },
                label = { Text("ایمیل") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
            )

            OutlinedTextField(
                value = password, onValueChange = { password = it },
                label = { Text("رمز عبور") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
                        Icon(if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = "نمایش رمز")
                    }
                }
            )

            error?.let { Text(it, color = Red, fontSize = 12.sp, textAlign = TextAlign.Center) }
            info?.let { Text(it, color = Mint, fontSize = 12.sp, textAlign = TextAlign.Center) }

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
                                val result = authenticate(identity.trim(), password, mode == "ثبت‌نام", name)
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
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                if (busy) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), color = Bg, strokeWidth = 2.dp)
                } else {
                    Text(if (mode == "ورود") "ورود به حساب" else "ایجاد حساب", fontSize = 16.sp)
                }
            }

            Text("ورود و ثبت‌نام با ایمیل از طریق سرور آریانت", color = Muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun Dashboard(
    modifier: Modifier = Modifier,
    onNavigate: (Int) -> Unit
) {

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(Bg)
            .padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(
            top = 24.dp,
            bottom = 28.dp
        )
    ) {

        item {

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {

                Column {

                    Text(
                        "سلام، خوش آمدی 👋",
                        color = Muted,
                        fontSize = 13.sp
                    )

                    Text(
                        "داشبورد من",
                        color = White,
                        fontSize = 25.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Box(
                    Modifier
                        .size(44.dp)
                        .background(Panel, CircleShape)
                        .clickable { onNavigate(4) },
                    contentAlignment = Alignment.Center
                ) {

                    Icon(
                        Icons.Rounded.NotificationsNone,
                        null,
                        tint = White
                    )
                }
            }
        }

        item {

            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Panel2, RoundedCornerShape(22.dp))
                    .padding(20.dp)
            ) {

                Row(verticalAlignment = Alignment.CenterVertically) {

                    Icon(
                        Icons.Rounded.Diamond,
                        null,
                        tint = Mint
                    )

                    Spacer(Modifier.width(8.dp))

                    Text(
                        "دارایی کل من",
                        color = Muted,
                        fontSize = 14.sp
                    )
                }

                Spacer(Modifier.height(12.dp))

                Text(
                    "۰ تومان",
                    color = White,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    "مجموع موجودی واقعی تمام حساب‌ها",
                    color = Muted,
                    fontSize = 12.sp
                )

                Spacer(Modifier.height(16.dp))

                HorizontalDivider(color = Color(0xFF33435C))

                Spacer(Modifier.height(12.dp))

                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {

                    Metric(
                        "درآمد این ماه",
                        "۰ تومان",
                        Mint
                    )

                    Metric(
                        "هزینه این ماه",
                        "۰ تومان",
                        Red
                    )
                }
            }
        }

        item {

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {

                SmallStat(
                    "کارهای باز",
                    "۰",
                    Icons.Rounded.Checklist,
                    Modifier.weight(1f)
                )

                SmallStat(
                    "تعداد حساب‌ها",
                    "۰",
                    Icons.Rounded.AccountBalance,
                    Modifier.weight(1f)
                )
            }
        }

        item {

            Text(
                "دسترسی سریع",
                color = White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        }

        item {

            val shortcuts = listOf(
                Triple("امور مالی", Icons.Rounded.Wallet, 1),
                Triple("کارها", Icons.Rounded.TaskAlt, 2),
                Triple("عادت‌ها", Icons.Rounded.TrackChanges, 4),
                Triple("خودرو", Icons.Rounded.DirectionsCar, 4),
                Triple("قرارها", Icons.Rounded.Event, 4),
                Triple("هدف‌ها", Icons.Rounded.EmojiEvents, 4)
            )

            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {

                shortcuts.chunked(3).forEach { row ->

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {

                        row.forEach { item ->

                            ShortcutCard(
                                title = item.first,
                                icon = item.second,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    onNavigate(item.third)
                                }
                            )
                        }
                    }
                }
            }
        }

        item {

            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Panel, RoundedCornerShape(18.dp))
                    .padding(16.dp)
            ) {

                Text(
                    "آخرین فعالیت‌ها",
                    color = White,
                    fontWeight = FontWeight.Bold
                )

                Spacer(Modifier.height(12.dp))

                Text(
                    "هنوز فعالیتی ثبت نشده است.",
                    color = Muted,
                    fontSize = 13.sp
                )
            }
        }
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
private fun SectionScreen(
    title: String,
    items: List<String>
) {

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg)
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(
            top = 24.dp,
            bottom = 28.dp
        )
    ) {

        item {

            Text(
                title,
                color = White,
                fontSize = 25.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(Modifier.height(10.dp))
        }

        items(items.size) { index ->

            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Panel, RoundedCornerShape(15.dp))
                    .clickable { }
                    .padding(18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {

                Text(
                    items[index],
                    color = White,
                    modifier = Modifier.weight(1f)
                )

                Icon(
                    Icons.Rounded.ChevronLeft,
                    null,
                    tint = Muted
                )
            }
        }
    }
}
