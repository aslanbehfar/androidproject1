package ir.behfar.lifemanager

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Bg = Color(0xFF0B1220)
private val Panel = Color(0xFF151F32)
private val Panel2 = Color(0xFF1B2940)
private val Mint = Color(0xFF42D6B2)
private val Muted = Color(0xFF91A0B8)
private val White = Color(0xFFF4F7FC)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { LifeManagerApp() }
    }
}

private data class Tab(val title: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)
private val tabs = listOf(
    Tab("خانه", Icons.Rounded.Home),
    Tab("مالی", Icons.Rounded.AccountBalanceWallet),
    Tab("کارها", Icons.Rounded.CheckCircle),
    Tab("گزارش", Icons.Rounded.BarChart),
    Tab("بیشتر", Icons.Rounded.GridView)
)

@Composable
fun LifeManagerApp() {
    var selected by remember { mutableIntStateOf(0) }
    var showAuth by remember { mutableStateOf(true) }
    var authMode by remember { mutableStateOf("ورود") }
    var identity by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    MaterialTheme(
        colorScheme = darkColorScheme(
            background = Bg, surface = Panel, primary = Mint,
            onBackground = White, onSurface = White, secondary = Color(0xFF8A9BFF)
        )
    ) {
        if (showAuth) {
            AuthScreen(authMode, { authMode = it }, identity, { identity = it },
                password, { password = it }) {
                // UI scaffold: connect to Worker authentication endpoints in backend phase.
                showAuth = false
            }
        } else {
            Scaffold(
                containerColor = Bg,
                bottomBar = {
                    NavigationBar(containerColor = Panel, contentColor = White) {
                        tabs.forEachIndexed { index, tab ->
                            NavigationBarItem(
                                selected = selected == index,
                                onClick = { selected = index },
                                icon = { Icon(tab.icon, contentDescription = tab.title) },
                                label = { Text(tab.title, fontSize = 11.sp) },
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
                    0 -> Dashboard(Modifier.padding(padding))
                    1 -> SectionScreen("امور مالی", listOf("ثبت تراکنش", "حساب‌های بانکی و نقدی", "بودجه ماهانه", "بدهی و طلب", "اقساط و وام", "پس‌انداز"))
                    2 -> SectionScreen("مدیریت کارها", listOf("کارهای امروز", "کارهای آینده", "کارهای انجام‌شده", "افزودن کار"))
                    3 -> SectionScreen("گزارش عملکرد", listOf("گزارش مالی ماه جاری", "درآمد و هزینه شش ماه اخیر", "تحلیل بودجه"))
                    else -> SectionScreen("امکانات LifeManager", listOf("عادت‌ها", "مدیریت خودرو", "مناسبت‌ها و قرارها", "اهداف", "یادآوری‌ها", "دستیار سریع", "تنظیمات حساب"))
                }
            }
        }
    }
}

@Composable
private fun AuthScreen(
    mode: String, setMode: (String) -> Unit,
    identity: String, setIdentity: (String) -> Unit,
    password: String, setPassword: (String) -> Unit,
    onContinue: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    Box(Modifier.fillMaxSize().background(Bg).padding(24.dp), contentAlignment = Alignment.Center) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(76.dp).background(Panel2, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.AutoAwesome, null, tint = Mint, modifier = Modifier.size(38.dp))
            }
            Text("LifeManager", color = White, fontSize = 29.sp, fontWeight = FontWeight.Bold)
            Text("مدیریت هوشمند زندگی و امور مالی", color = Muted)
            Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp)).padding(4.dp)) {
                listOf("ورود", "ثبت‌نام").forEach {
                    Box(Modifier.weight(1f).background(if (mode == it) Panel2 else Color.Transparent, RoundedCornerShape(10.dp))
                        .clickable { setMode(it) }.padding(12.dp), contentAlignment = Alignment.Center) {
                        Text(it, color = if (mode == it) Mint else Muted, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            if (mode == "ثبت‌نام") {
    OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        label = { Text("نام نمایشی") },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true
    )
}
            OutlinedTextField(identity, setIdentity, label = { Text("ایمیل یا شماره موبایل") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            OutlinedTextField(password, setPassword, label = { Text("رمز عبور") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Button(onClick = onContinue, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp)) {
                Text(if (mode == "ورود") "ورود به حساب" else "ایجاد حساب", fontSize = 16.sp)
            }
            Text("ورود با ایمیل یا شماره موبایل", color = Muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun Dashboard(modifier: Modifier = Modifier) {
    LazyColumn(
        modifier.fillMaxSize().background(Bg).padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(top = 24.dp, bottom = 22.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("سلام، خوش آمدی 👋", color = Muted, fontSize = 13.sp)
                    Text("داشبورد من", color = White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                }
                Box(Modifier.size(44.dp).background(Panel, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.NotificationsNone, null, tint = White)
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().background(Panel2, RoundedCornerShape(22.dp)).padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Diamond, null, tint = Mint)
                    Spacer(Modifier.width(8.dp))
                    Text("دارایی کل من", color = Muted, fontSize = 14.sp)
                }
                Spacer(Modifier.height(12.dp))
                Text("۰ تومان", color = White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Text("مجموع موجودی واقعی تمام حساب‌ها", color = Muted, fontSize = 12.sp)
                Spacer(Modifier.height(16.dp))
                HorizontalDivider(color = Color(0xFF33435C))
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Metric("درآمد این ماه", "۰ تومان", Mint)
                    Metric("هزینه این ماه", "۰ تومان", Color(0xFFFF8B8B))
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SmallStat("کارهای باز", "۰", Icons.Rounded.Checklist, Modifier.weight(1f))
                SmallStat("تعداد حساب‌ها", "۰", Icons.Rounded.AccountBalance, Modifier.weight(1f))
            }
        }
        item { Text("دسترسی سریع", color = White, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
        item {
            val shortcuts = listOf(
                "امور مالی" to Icons.Rounded.Wallet,
                "کارها" to Icons.Rounded.TaskAlt,
                "عادت‌ها" to Icons.Rounded.TrackChanges,
                "خودرو" to Icons.Rounded.DirectionsCar,
                "قرارها" to Icons.Rounded.Event,
                "هدف‌ها" to Icons.Rounded.EmojiEvents
            )
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                shortcuts.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { (title, icon) ->
                            Column(Modifier.weight(1f).background(Panel, RoundedCornerShape(16.dp)).padding(vertical = 18.dp),
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(icon, null, tint = Mint, modifier = Modifier.size(25.dp))
                                Spacer(Modifier.height(8.dp))
                                Text(title, color = White, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(18.dp)).padding(16.dp)) {
                Text("آخرین فعالیت‌ها", color = White, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                Text("هنوز فعالیتی ثبت نشده است.", color = Muted, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun Metric(title: String, value: String, color: Color) {
    Column {
        Text(title, color = Muted, fontSize = 12.sp)
        Text(value, color = color, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}

@Composable
private fun SmallStat(title: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier) {
    Row(modifier.background(Panel, RoundedCornerShape(16.dp)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Mint)
        Spacer(Modifier.width(9.dp))
        Column {
            Text(value, color = White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text(title, color = Muted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun SectionScreen(title: String, items: List<String>) {
    Column(Modifier.fillMaxSize().background(Bg).padding(20.dp)) {
        Text(title, color = White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(20.dp))
        items.forEach { item ->
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp).background(Panel, RoundedCornerShape(15.dp)).clickable { }.padding(18.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(item, color = White, modifier = Modifier.weight(1f))
                Icon(Icons.Rounded.ChevronLeft, null, tint = Muted)
            }
        }
    }
}
