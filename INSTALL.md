# Installing TV Settings

This takes about ten minutes and needs no second computer.
The steps match Fire OS 7 and newer (Android 7.1+); 

## 1. Install Downloader
1. Open the Amazon Appstore and search for **Downloader**.
2. Install it, open it, and allow it to install apps (2.4).

## 2. Turn on Developer options
1. Settings → My Fire TV → About.
2. Click the device name seven times until it says you are now a developer.
3. Back to My Fire TV → Developer options.
4. Turn on **ADB debugging**. Turn on **Apps from Unknown Sources**.

## 3. Install Shizuku and APK(s)
In Downloader, enter each address and install the APK it gives you:
- **Shizuku**: https://github.com/RikkaApps/Shizuku/releases
- **SelfieStick** https://github.com/throwarray/selfiestick/releases
- **TV Settings**: https://github.com/throwarray/tv-settings/releases

## 4. Start Shizuku with SelfieStick and grant permission to TV Settings.
Shizuku needs to be running before TV Settings can use it;
SelfieStick can self-connect and start Shizuku without the need for a 2nd device.
Otherwise, Fire OS blocks self adb connection and Shizuku must be started from another device.
If the libshizuku.so path isn't executable you can copy it to /data/local/tmp/shizuku and launch it from there.

## If something doesn't work
- **A Shizuku feature is greyed out:** Shizuku isn't running or TV Settings isn't allowed.
- **Shizuku stops after a restart:** start it again with SelfieStick, or turn on SelfieStick's boot start.
