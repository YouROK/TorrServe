# TorrServe

Download torrent files.

[<img src="https://fdroid.gitlab.io/artwork/badge/get-it-on.png"
     alt="Get it on F-Droid"
     height="80">](https://f-droid.org/packages/ru.yourok.torrserve/)

![torrserve](https://user-images.githubusercontent.com/53379023/140739930-4c41670f-f807-4a81-9462-e4beae8474d3.png)

Application for downloading torrents as `HTTP` files.
**If your provider blocks torrents, be careful**.
The cache is stored in `RAM`, so the internal memory is not damaged.
The application consists of two parts, a server and a client, this is a client for Android.
Server source: https://github.com/YouROK/TorrServer

After first load, you need to download server from `Updates -> Update server from network` or choose any remote one.

## Open a magnet link from another Android app

Pass the optional `playerPackage` string extra to request a specific player for this torrent.
TorrServe sends the selected file's HTTP stream to that package using `ACTION_VIEW` with
the file's MIME type. If the requested app cannot open the stream, TorrServe uses its
normal player selection flow.

```kotlin
val intent = Intent(Intent.ACTION_VIEW, Uri.parse(magnetUri))
    .setPackage("ru.yourok.torrserve")
    .putExtra("action", "play")
    .putExtra("playerPackage", "com.example.player")

startActivity(intent)
```
