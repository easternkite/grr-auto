package run.thespot.grrauto.core.network

interface DeviceActions {
    fun openWifi()
    fun newPassword(onChange: (String) -> Unit)
}
