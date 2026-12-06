XENON - Android TV video player
================================
1) Open this folder in Android Studio (Hedgehog or newer) and wait for Gradle sync.
2) Build > Build Bundle(s) / APK(s) > Build APK(s)
3) APK: app/build/outputs/apk/debug/app-debug.apk
4) Copy the APK to a USB stick, plug it into the TV, install it with a file manager
   (enable "Install unknown apps" for that file manager).
Remote: LEFT/RIGHT = -/+10s (hold = 30s), OK = pause, UP/DOWN = show controls, BACK = exit.

Build without Android Studio (GitHub):
1) Create a free GitHub account and a new repository, upload ALL files of this folder (including the hidden .github folder).
2) Open the Actions tab > "Build XENON APK" > wait ~5 minutes.
3) Open the finished run and download the artifact "XENON-apk" (contains app-debug.apk).

How to organize the USB stick (XENON finds the sections automatically)
======================================================================
Movies/                       (also: أفلام, Films)
   Dune.mp4
   Dune.jpg                   <- poster, same name as the video
   Dune-backdrop.jpg          <- optional big background image
   Dune.txt                   <- optional description text
   Arrival/                   <- or one folder per movie:
      arrival.mkv, poster.jpg, backdrop.jpg, info.txt
Series/                       (also: مسلسلات, TV)
   Silo/
      poster.jpg, backdrop.jpg, info.txt
      S01E01.mkv, S01E02.mkv ...      (or Season 1/, Season 2/ sub-folders)
Any other video on the device appears in the row "فيديوهات أخرى".
Images: jpg / jpeg / png / webp.
