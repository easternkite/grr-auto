package run.thespot.grrauto.android

import android.app.AlertDialog
import android.content.Intent
import android.net.ConnectivityManager
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.widget.EditText
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import run.thespot.grrauto.*
import run.thespot.grrauto.core.network.*

class MainActivity : ComponentActivity(), DeviceActions {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Wifi.manager = getSystemService(ConnectivityManager::class.java)!!
        startForegroundService(Intent(this, BridgeService::class.java))
        val weft = runtime
        setContent { App(weft, this) }
    }
    override fun openWifi() {
        startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
    }
    override fun newPassword(onChange: (String) -> Unit) {
        val field = EditText(this).apply {
            hint = "영문, 숫자, 기호 8~63자"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        }
        AlertDialog.Builder(this).setTitle("새 Wi-Fi 비밀번호").setView(field)
            .setNegativeButton("취소", null).setPositiveButton("입력") { _, _ ->
                onChange(field.text.toString())
            }.show()
    }
}
