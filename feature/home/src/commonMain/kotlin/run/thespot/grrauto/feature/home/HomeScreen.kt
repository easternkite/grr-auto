package run.thespot.grrauto.feature.home

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import kotlinx.coroutines.*
import kotlin.time.TimeSource
import androidx.compose.ui.platform.LocalWindowInfo
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import org.koin.core.annotation.*
import run.thespot.grrauto.core.network.*
import run.thespot.weft.core.designsystem.*
import run.thespot.weft.navigation.*
import kotlin.math.*

val LocalActions = staticCompositionLocalOf<DeviceActions?> { null }

@Module
@ComponentScan
class HomeModule

@Serializable
data object HomeRoute : NavKey

@Factory(binds = [WeftNavEntry::class])
class HomeNavEntry : WeftNavEntry {
    override val routes = listOf(weftNavRoute<HomeRoute>())
    override fun install(scope: EntryProviderScope<NavKey>) {
        scope.entry<HomeRoute> {
            val state = remember { Console() }
            LaunchedEffect(state) { state.run("reload") }
            LaunchedEffect(state) {
                while (true) { delay(5000); state.poll() }
            }
            HomeScreen(state)
        }
    }
}

private val wide = Modifier.fillMaxWidth()
private val mint = Color(0xff65f9cc)
private val horizontal = listOf("left","center","right")
private val vertical = listOf("top","center","bottom")

@Composable
internal fun HomeScreen(s: Console) {
    val colors = LocalWeftTheme.current.colors
    val spaces = LocalWeftTheme.current.spacing
    val actions = LocalActions.current
    val scope = rememberCoroutineScope()
    val connected = s.original != null
    fun launch(action: String) { scope.launch { s.run(action) } }
    val heading = when (s.confirm) {
        "save" -> "저장할까요?"
        "exit" -> "체험을 마칠까요?"
        "reboot" -> "동글을 재부팅할까요?"
        else -> "설정을 다시 불러올까요?"
    }
    WeftScaffold { insets ->
        Column(Modifier.fillMaxSize().padding(insets).imePadding().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(spaces.md)) {
            Row(wide.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                WeftText("GRR Auto", Modifier.weight(1f), WeftTextRole.Headline)
                WeftButton(if (s.demo) "체험 종료" else "Wi-Fi 설정", {
                    if (s.demo) s.confirm = "exit" else actions?.openWifi()
                }, variant = WeftButtonVariant.Text, enabled = !s.busy)
            }
            if (connected) WeftSegmentedControl(listOf("기기","화면","오버레이","로그"), s.tab,
                { s.tab = it }, wide, !s.busy)
            if (s.message.isNotBlank()) WeftText(s.message, role = WeftTextRole.Label, color = colors.primary)
            key(s.tab, connected) {
                Column(wide.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(spaces.lg)) {
                    if (!connected || s.tab == 0) Header(s)
                    if (!connected) {
                        WeftText("동글에 연결하기", role = WeftTextRole.Title)
                        WeftListItem("Wi-Fi에서 GRR-AA 선택", supporting = "이름을 바꿨다면 변경한 이름을 선택하세요.",
                            showsChevron = true, onClick = { actions?.openWifi() })
                        WeftListItem("인터넷 없이 연결 유지", supporting = "이 화면으로 돌아와 동글 찾기를 누르세요.")
                        WeftButton(if (s.busy) "찾는 중…" else "동글 찾기", { launch("reload") }, wide, !s.busy)
                        WeftButton("연결 없이 체험하기", { s.receive(sample,true) }, wide, !s.busy, WeftButtonVariant.Secondary)
                    } else when (s.tab) {
                        0 -> {
                            Device(s)
                            WeftButton("동글 재부팅", { s.confirm = "reboot" }, wide, !s.busy && !s.demo && !s.dirty, WeftButtonVariant.Secondary)
                        }
                        1 -> Projection(s)
                        2 -> Overlay(s)
                        3 -> {
                            WeftText("최근 로그", role = WeftTextRole.Title)
                            WeftText(s.config.str("logfile"), role = WeftTextRole.Caption)
                            WeftButton("최근 100줄 불러오기", { launch("logs") }, wide, !s.busy)
                            WeftTextField(s.filter, { s.filter = it }, wide, "로그 검색")
                            SelectionContainer {
                                WeftText(s.logs.lines().filter { it.contains(s.filter,true) }.joinToString("\n").ifBlank { "표시할 로그가 없습니다." },
                                    role = WeftTextRole.Caption)
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
            if (connected) Row(wide.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WeftButton(if (s.dirty) "변경 취소" else "새로고침", {
                    if (s.dirty) s.confirm = "reload" else launch("reload")
                }, Modifier.weight(1f), !s.busy, WeftButtonVariant.Secondary)
                WeftButton(if (s.busy) "처리 중…" else if (s.demo) "체험 적용" else "설정 저장", {
                    val error = s.validation()
                    if (error != null) s.message = error else s.confirm = "save"
                }, Modifier.weight(1f), s.dirty && !s.busy)
            }
        }
    }
    WeftConfirmDialog(s.confirm.isNotEmpty(), { s.confirm = "" }, heading, "확인", {
        val action = s.confirm
        s.confirm = ""
        launch(action)
    }, "취소", text = when(s.confirm) {
        "reboot" -> "Wi-Fi와 Android Auto 연결이 끊깁니다. 주차 중에만 진행하세요."
        "save" -> if (s.demo) "실제 동글에는 적용되지 않습니다." else if ("media_dump_base_port" in s.edits && s.port != null)
            "MITM과 미디어 공유를 켭니다. 같은 네트워크에서 영상과 통화 등 음성 스트림에 인증 없이 접근할 수 있습니다. 신뢰하는 네트워크에서만 사용하세요. 저장 후 AA 연결을 끊고 다시 연결해야 미리보기가 열립니다(동글 재부팅 불필요). 다른 변경 사항도 함께 저장합니다."
        else "설정 ${s.edits.size}개" +
            (if (s.style != s.original?.overlay) " 및 오버레이 디자인" else "") +
            "를 저장합니다. 미디어·MITM·오버레이 변경은 AA 재연결 후, Wi-Fi 변경은 동글 재부팅 후 적용됩니다."
        else -> "저장하지 않은 변경 사항은 사라집니다."
    })
}

@Composable
private fun Header(s: Console) {
    val data = s.original
    Box(wide.height(174.dp).clip(RoundedCornerShape(24.dp))
        .background(Brush.linearGradient(listOf(Color(0xff102452),Color(0xff1647a8),Color(0xff2876ee))))) {
        Canvas(Modifier.align(Alignment.CenterEnd).size(150.dp).offset(x = 10.dp, y = 6.dp)) {
            val r = size.minDimension * .39f
            repeat(41) { i ->
                val angle = (135 + i * 6.75f) * PI / 180
                val dir = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                drawLine(if (i < 28) mint else Color.White.copy(.25f),
                    center + dir * (r - if (i%5==0) 15.dp.toPx() else 7.dp.toPx()),center + dir*r,
                    2.dp.toPx(),StrokeCap.Round)
            }
            drawCircle(Color.White.copy(.14f),r*.56f, style=Stroke(1.dp.toPx()))
            drawLine(Color.White,center,center + Offset(.42f,-.55f)*r,4.dp.toPx(),StrokeCap.Round)
            drawCircle(Color.White,6.dp.toPx())
            drawCircle(Color(0xff17459b),3.dp.toPx())
        }
        Column(Modifier.padding(20.dp).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
            WeftText(when { s.demo -> "●  체험 모드"; data == null -> if (s.awaitingReboot) "◌  동글 재부팅 대기" else "○  연결 대기"; s.online -> "●  동글 응답 확인"; else -> "◌  동글 응답 없음 · 마지막 설정 표시 중" },role = WeftTextRole.Label,color = mint)
            WeftText(data?.config?.str("ssid") ?: "GRR-AA",Modifier.fillMaxWidth(.62f),WeftTextRole.Headline,Color.White,maxLines=2)
            WeftText(if (data == null) "Radxa ZERO 3W\n10.0.0.1" else data.version.str("model")+"   ·   v"+data.version.str("version")+"\n"+data.config.str("band")+" GHz    /    CH "+data.config.str("channel"),
                role=WeftTextRole.Label,color=Color(0xffdfeaff))
        }
    }
}

@Composable
private fun Device(s: Console) {
    val actions = LocalActions.current
    val band = s.config.str("band")
    val channels = if (band=="5") listOf(36,40,44,48) else listOf(1,6,11)
    WeftText("Wi-Fi",role=WeftTextRole.Title)
    WeftTextField(s.config.str("ssid"),{ s.set("ssid",JsonPrimitive(it)) },wide,"네트워크 이름",!s.busy)
    WeftListItem("비밀번호", supporting=if ("wpa_passphrase" in s.edits) "새 비밀번호 입력됨" else "변경하지 않음",
        showsChevron=true,onClick={ if (!s.busy) actions?.newPassword { s.set("wpa_passphrase",JsonPrimitive(it)) } })
    WeftSegmentedControl(listOf("2.4 GHz","5 GHz"),if (band=="5") 1 else 0,{
        s.set("band",JsonPrimitive(if (it==1) "5" else "2.4"))
        s.set("channel",JsonPrimitive(if (it==1) 36 else 6))
    },wide,!s.busy)
    WeftText("채널  "+s.config.str("channel")+"     ·     국가  "+s.config.str("country_code"),role=WeftTextRole.Label)
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        channels.forEach { ch -> WeftChip(ch.toString(),s.config.str("channel")==ch.toString(),{s.set("channel",JsonPrimitive(ch))},enabled=!s.busy) }
    }
    if (s.config.str("country_code")!="KR") WeftButton("대한민국으로 설정",{s.set("country_code",JsonPrimitive("KR"))},enabled=!s.busy)
    Toggle(s,"external_antenna","외장 안테나","실제 안테나를 장착한 경우에만 사용")
    Toggle(s,"enable_ssh","SSH","점검 후에는 꺼 두세요.")
    WeftText("네트워크 설정을 저장한 뒤 재부팅하세요.",role=WeftTextRole.Caption)
    WeftText(when (s.timeSynced) {
        true -> "동글 시간 동기화됨" + (s.lastTimeSyncLabel?.let { " · 마지막 동기화 $it" } ?: "") +
            " · 30초마다 자동 동기화"
        false -> "동글 시간 동기화 실패 · 자동 재시도 중" +
            (s.lastTimeSyncLabel?.let { " (마지막 성공 $it)" } ?: "")
        null -> "동글 시간 동기화 확인 중" +
            (s.lastTimeSyncLabel?.let { " · 마지막 동기화 $it" } ?: "")
    },role=WeftTextRole.Caption)
}

@Composable
private fun Toggle(s: Console, key: String, label: String, hint: String) {
    WeftListItem(label,supporting=hint,trailing={
        WeftSwitch(s.config.str(key)=="true",{
            s.set(key,JsonPrimitive(it))
            if (key=="overlay_enabled" && it) s.set("mitm",JsonPrimitive(true))
        },enabled=!s.busy)
    })
}

@Composable
private fun Projection(s: Console) {
    key(s.original, s.port, s.config.str("mitm")) { ProjectionPreview(s) }
    WeftDivider()
    WeftText("화면 설정",role=WeftTextRole.Title)
    Toggle(s,"mitm","MITM 모드","동글에서 화면과 센서 데이터를 처리합니다.")
    val dpi = s.config.str("dpi").toIntOrNull() ?: 0
    WeftCard(wide) {
        WeftText(if (dpi==0) "차량 기본 DPI" else "$dpi DPI",role=WeftTextRole.Amount)
        WeftSlider(if (dpi==0) 160f else dpi.toFloat(), { s.set("dpi",JsonPrimitive(it.roundToInt())) },80f..300f,wide,!s.busy)
        WeftText("낮출수록 더 많은 정보가 표시됩니다. MITM 모드에서 적용됩니다.",role=WeftTextRole.Caption)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf(0,130,160).forEach { value ->
                WeftChip(if (value==0) "기본" else "$value",dpi==value,{s.set("dpi",JsonPrimitive(value))},enabled=!s.busy)
            }
        }
    }
    Toggle(s,"collect_location","차량 GPS 공유","지원 차량에서 동글의 로컬 WebSocket으로 위치를 제공합니다.")
    WeftText("미디어·MITM 변경은 저장 후 AA 연결을 끊고 다시 연결해야 적용됩니다. 동글 재부팅은 필요 없습니다.",role=WeftTextRole.Caption)
}

@Composable
private fun Overlay(s: Console) {
    Toggle(s,"overlay_enabled","화면 오버레이","켜면 MITM도 활성화됩니다. 저장 후 AA 연결을 끊고 다시 연결해야 적용됩니다.")
    val style = s.style
    val x = horizontal.indexOf(style.str("anchor_horizontal")).coerceAtLeast(0)
    val y = vertical.indexOf(style.str("anchor_vertical")).coerceAtLeast(0)
    val scale = style.str("text_scale").toIntOrNull() ?: 2
    val alpha = style.str("box_opacity_percent").toIntOrNull() ?: 75
    val rgb = (style["text_rgb"] as? JsonArray)?.map { it.jsonPrimitive.int } ?: listOf(255,255,255)
    val label = style.str("text").replace("{{speed_kmh:0}}","82").replace("{{time}}","14:32")
    fun anchor(i: Int,j: Int) {
        s.paint("anchor_horizontal",JsonPrimitive(horizontal[i]))
        s.paint("anchor_vertical",JsonPrimitive(vertical[j]))
        s.paint("offset_x_px",JsonPrimitive(12))
        s.paint("offset_y_px",JsonPrimitive(12))
    }
    Box(wide.aspectRatio(2.05f).clip(RoundedCornerShape(18.dp)).background(Color(0xff17283b))
        .pointerInput(s.busy) {
            if (!s.busy) detectDragGestures { change,_ ->
                anchor((change.position.x*3/size.width).toInt().coerceIn(0,2),(change.position.y*3/size.height).toInt().coerceIn(0,2))
            }
        }) {
        SampleRoad()
        WeftText(label.ifBlank { "GRR Auto" },Modifier.align(BiasAlignment(x-1f,y-1f)).padding(8.dp)
            .background(Color.Black.copy(alpha=alpha/100f),RoundedCornerShape(7.dp)).padding(6.dp),
            when(scale){1->WeftTextRole.Caption;2->WeftTextRole.Body;3->WeftTextRole.Title;else->WeftTextRole.Headline},
            Color(rgb[0],rgb[1],rgb[2]),maxLines=3)
    }
    WeftText("예시 화면 · 드래그해 위치를 선택하세요.",role=WeftTextRole.Caption)
    WeftSegmentedControl(listOf("왼쪽","가운데","오른쪽"),x,{anchor(it,y)},wide,!s.busy)
    WeftSegmentedControl(listOf("위","중간","아래"),y,{anchor(x,it)},wide,!s.busy)
    WeftTextField(style.str("text"),{s.paint("text",JsonPrimitive(it))},wide,"표시할 문구",!s.busy,false)
    WeftButton("속도와 시각 넣기",{s.paint("text",JsonPrimitive("{{speed_kmh:0}} km/h   |   {{time}}"))},wide,!s.busy,WeftButtonVariant.Secondary)
    WeftText("차량이 속도를 제공해야 값이 표시됩니다. 한글은 동글에 별도 폰트가 필요합니다.",role=WeftTextRole.Caption)
    WeftText("글자 크기   $scale",role=WeftTextRole.Label)
    WeftSlider(scale.toFloat(),{s.paint("text_scale",JsonPrimitive(it.roundToInt()))},1f..(if(style.str("font_path").isBlank()) 6f else 64f),wide,!s.busy)
    WeftText("배경 불투명도   $alpha%",role=WeftTextRole.Label)
    WeftSlider(alpha.toFloat(),{s.paint("box_opacity_percent",JsonPrimitive(it.roundToInt()))},0f..100f,wide,!s.busy)
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        mapOf("흰색" to listOf(255,255,255),"민트" to listOf(92,255,201),"노랑" to listOf(255,210,50)).forEach { (name,c) ->
            WeftChip(name,c==rgb,{ s.paint("text_rgb",JsonArray(c.map { JsonPrimitive(it) })) },enabled=!s.busy)
        }
    }
    WeftText("오버레이 켜기/끄기는 AA 세션 시작 시점에 고정됩니다. 저장 후 AA를 다시 연결하세요(동글 재부팅 불필요). /dev/shm 파일은 재부팅하면 지워질 수 있습니다.",role=WeftTextRole.Caption)
}

@Preview
@Composable
fun HomePreview() {
    val state = remember { Console().apply { receive(sample,true) } }
    run.thespot.weft.core.WeftApp(run.thespot.weft.core.Weft(listOf(run.thespot.weft.designsystem.montage.koin.MontageDesignSystemWeftContribution()))) {
        HomeScreen(state)
    }
}
@Preview
@Composable
private fun PartsPreview() {
    val s = remember { Console().apply { receive(sample,true) } }
    run.thespot.weft.core.WeftApp(run.thespot.weft.core.Weft(listOf(run.thespot.weft.designsystem.montage.koin.MontageDesignSystemWeftContribution()))) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Header(s)
            Device(s)
            Toggle(s,"mitm","MITM","")
            SampleRoad()
            ProjectionPreview(s)
            Projection(s)
            Overlay(s)
        }
    }
}

@Composable
private fun SampleRoad() {
        Canvas(Modifier.fillMaxSize()) {
            val w=size.width
            val h=size.height
            repeat(12) { i ->
                drawLine(Color(0xff30445b),Offset(w*i/9-h*.5f,0f),Offset(w*i/9,h),3.dp.toPx())
                drawLine(Color(0xff30445b),Offset(0f,h*i/6),Offset(w,h*i/6-w*.22f),3.dp.toPx())
            }
            val path = Path().apply { moveTo(.48f*w,h); lineTo(.44f*w,.59f*h); lineTo(.63f*w,.5f*h); lineTo(.58f*w,0f) }
            drawPath(path,Color(0xff579dff),style=Stroke(6.dp.toPx(),join=StrokeJoin.Round))
            drawCircle(Color.White,8.dp.toPx(),Offset(.45f*w,.69f*h))
            drawCircle(Color(0xff2373ee),5.dp.toPx(),Offset(.45f*w,.69f*h))
        }
}

internal expect fun decodeProjection(bytes: ByteArray): ImageBitmap

@Composable
private fun ProjectionPreview(s: Console) {
    val configured = s.port != null && s.config.str("mitm") == "true"
    val ready = configured && "media_dump_base_port" !in s.edits && "mitm" !in s.edits && !s.reconnectRequired
    val focused = LocalWindowInfo.current.isWindowFocused
    var auto by remember { mutableStateOf(false) }
    var request by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var frame by remember { mutableStateOf<ProjectedFrame?>(null) }
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    var received by remember { mutableStateOf(TimeSource.Monotonic.markNow()) }
    var age by remember { mutableStateOf<Long?>(null) }
    var error by remember { mutableStateOf("") }
    LaunchedEffect(frame,focused) {
        val initial = frame?.age ?: return@LaunchedEffect
        while (focused) {
            age = initial + received.elapsedNow().inWholeSeconds
            delay(1000)
        }
    }
    LaunchedEffect(ready, auto, request, focused, s.busy) {
        if (!ready || s.demo || !focused || s.busy || (!auto && request == 0)) return@LaunchedEffect
        do {
            loading = true
            try {
                val next = s.client.preview(frame)
                if (next !== frame) {
                    image = withContext(Dispatchers.Default) { decodeProjection(next.png) }
                    received = TimeSource.Monotonic.markNow()
                    age = next.age
                    frame = next
                }
                error = ""
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = when (e) {
                    is FramePending -> s.previewMessage(e)
                    is DongleHttp -> "동글이 오류를 반환했습니다 (HTTP ${e.status}). 잠시 후 다시 시도하세요."
                    else -> "화면을 불러오지 못했습니다. 동글 Wi-Fi를 확인하세요."
                }
            } finally { loading = false }
            if (!auto) break
            delay(5000)
        } while (isActive)
    }

    WeftText("프로젝션 미리보기",role=WeftTextRole.Title)
    val bitmap = image
    Box(wide.aspectRatio(if (bitmap == null) 2.05f else (bitmap.width.toFloat()/bitmap.height).coerceIn(.8f,3f))
        .clip(RoundedCornerShape(18.dp)).background(Color(0xff17283b)),contentAlignment=Alignment.Center) {
        when {
            s.demo -> {
                SampleRoad()
                WeftText("예시 화면",Modifier.align(Alignment.TopStart).padding(12.dp),WeftTextRole.Label,mint)
                WeftText("82 km/h   |   14:32",Modifier.align(Alignment.TopEnd).padding(12.dp),WeftTextRole.Label,Color.White)
            }
            bitmap != null -> Image(bitmap,"Android Auto 메인 화면",Modifier.fillMaxSize())
            else -> WeftText(when {
                !configured -> "미디어 공유 꺼짐"
                s.reconnectRequired -> "AA 연결을 끊고 다시 연결하세요"
                !ready -> "설정을 저장하세요"
                loading -> "화면을 불러오는 중…"
                else -> "Android Auto 연결 후 화면을 불러오세요"
            },Modifier.padding(16.dp),WeftTextRole.Label,Color.White)
        }
    }
    if (s.demo) {
        WeftText("체험용 화면입니다. 동글 연결 시 최근 캡처를 볼 수 있습니다.",role=WeftTextRole.Caption)
    } else {
        if (bitmap != null) WeftText("마지막 캡처  ·  " + (age?.let { "$it"+"초 전" } ?: "시각 미상") +
            "  ·  ${bitmap.width} × ${bitmap.height}",role=WeftTextRole.Caption)
        if (error.isNotBlank()) WeftText(error,role=WeftTextRole.Label,color=LocalWeftTheme.current.colors.error)
        if (s.reconnectRequired) {
            WeftText("저장한 미디어·MITM·오버레이 설정은 AA 세션 시작 시점에 고정됩니다. AA 연결을 끊고 다시 연결한 뒤 아래 버튼을 누르세요. 동글 재부팅은 필요 없습니다.",
                role=WeftTextRole.Label, color=LocalWeftTheme.current.colors.primary)
            WeftButton("AA 다시 연결했어요", { s.markReconnected(); request++ }, wide, !s.busy)
        }
        if (ready) {
            WeftButton(if (loading) "불러오는 중…" else "화면 불러오기", { request++ }, wide, !loading && !s.busy)
            WeftListItem("자동 새로고침", supporting="이 탭에서 5초 간격으로 확인",trailing={
                WeftSwitch(auto,{ auto = it; request = 0 })
            })
        }
    }
    WeftListItem("미디어 공유",supporting=if (s.port == null) "켜면 MITM도 활성화됩니다." else "기본 포트 ${s.port}",
        trailing={ WeftSwitch(s.port != null, s::setPreview, enabled=!s.busy) })
    WeftText("같은 네트워크에 영상과 음성 포트가 열립니다. 켜고 저장한 뒤 AA 연결을 끊고 다시 연결해야 미리보기가 열립니다. 사용 후에는 공유를 끄고 저장한 뒤 AA를 다시 연결하세요.",role=WeftTextRole.Caption)
}
