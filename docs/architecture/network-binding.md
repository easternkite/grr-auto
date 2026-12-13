# Network binding — why HTTP goes through a socket factory

`core/network/src/androidMain/.../Wifi.kt` decides which network the app's HTTP traffic uses. It is
short, and every line of it exists because of a specific Android behaviour.

## The problem

The phone is connected to the board's Wi-Fi (`GRR-AA`) to talk to `http://10.0.0.1/`, and that Wi-Fi
has **no internet**. Android keeps mobile data as the default network in that situation (the "this
Wi-Fi has no internet — stay connected?" prompt is how the user keeps it at all). A plain OkHttp call
then either goes out over mobile data, where `10.0.0.1` is meaningless, or is captured by whatever
VPN owns the default route. Both fail, and neither failure says "wrong network".

## The binding

```kotlin
object Wifi { lateinit var manager: ConnectivityManager }   // set in MainActivity.onCreate

internal actual fun wifiClient(): HttpClient {
    val network = manager.allNetworks.firstOrNull { network ->
        manager.getNetworkCapabilities(network)?.hasTransport(TRANSPORT_WIFI) == true &&
        manager.getLinkProperties(network)?.linkAddresses
            ?.any { it.address.hostAddress?.startsWith("10.0.0.") == true } == true
    } ?: error("No dongle Wi-Fi")

    return HttpClient(OkHttp) {
        followRedirects = false
        expectSuccess = true
        install(HttpTimeout) { connectTimeoutMillis = 3_000; requestTimeoutMillis = 12_000 }
        engine { config {
            socketFactory(network.socketFactory)   // every socket is created on that network
            proxy(Proxy.NO_PROXY)                  // a user VPN/proxy must not see board traffic
            retryOnConnectionFailure(false)
        } }
    }
}
```

`network.socketFactory` is the whole trick: sockets created from it are bound to that `Network`, so
routing, DNS, and the default network stop mattering. `Proxy.NO_PROXY` keeps OkHttp from honouring a
system proxy for a host that is only reachable on the board subnet.

## Detection rules, and their costs

| Rule | Reason | Consequence to remember |
| --- | --- | --- |
| `TRANSPORT_WIFI` | The board is a Wi-Fi AP | A board reached over USB/Ethernet (`wired` config) is out of scope |
| link address starts with `10.0.0.` | The board's default subnet; readable without location permission and without the SSID | A board configured to another subnet cannot be found — the app's base URL is fixed to `10.0.0.1/` too |
| first match wins | One board at a time | Two 10.0.0.x Wi-Fi networks would be ambiguous; a parked car has one |
| no match → `error("No dongle Wi-Fi")` | Fail before the request, with one message | Surfaces as `GRR-AA Wi-Fi와 동글 전원을 확인한 뒤 다시 시도하세요.` |

The SSID is **not** used for matching. Reading it needs location permission on modern Android, and
the user may rename the network on the 기기 tab — the subnet is the stable fact.

## Where the pieces are wired

- `MainActivity.onCreate` sets `Wifi.manager` before `setContent`, so the first `LaunchedEffect`
  reload already has a client. Clearing it is not needed: the activity is the app's only entry point.
- `Wifi.manager` is a process-wide `lateinit`; a host test never touches it, because
  `WeftNetworkClient`'s internal constructor takes `open: () -> HttpClient` instead.
- `logTail` (same file) reads the `/download` response on `Dispatchers.IO` and hands the tar walk to
  `readTar`. It is a sibling of the socket code only because both are Android-specific; it has
  nothing to do with network selection.

## Manifest permissions

```xml
<uses-permission android:name="android.permission.INTERNET"/>
<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE"/>
<uses-permission android:name="android.permission.CHANGE_NETWORK_STATE"/>
```

`INTERNET` and `ACCESS_NETWORK_STATE` are what the code uses. `CHANGE_NETWORK_STATE` is declared but
not used by app code: the app opens the system Wi-Fi screen (`Settings.ACTION_WIFI_SETTINGS`) and lets
the user join the network there, rather than calling `WifiManager` itself. Removing the declaration
is safe; adding a `WifiManager` call is a product decision (it would need location permission and a
network suggestion flow), not a tweak.

The manifest also pins `android:networkSecurityConfig="@xml/network"`; the board is plain HTTP, so the
config permits cleartext for the app's own traffic. Nothing else in the app should become cleartext.

## If the board moves

Changing the base URL, the subnet prefix, or the transport is a three-place change: `WeftNetworkClient`'s
default base, the `startsWith` prefix here, and the README/connect-screen copy that names `GRR-AA` and
`10.0.0.1`. Record it in [architecture/README.md](README.md) as well, because every screen and both
docs about the contract assume that address.
