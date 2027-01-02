# Friends who try the Android app

The test build goes to <https://github.com/mahak867/Keepsky/releases/tag/android-test>. It is the released app in
everything but its name ("Keepsky Test"), its key, and that it brings itself up to date. It doesn't use adsb.fi.

## Once: the key

Android lets a new version replace an old one only when both are signed with the same key. That key is made from one long
password, which only you have:

1. Let your password manager make a password of 40 characters or more, and keep it there under "Keepsky test builds".
2. On GitHub: the repository > Settings > Secrets and variables > Actions > New repository secret. Name:
   `KEEPSKY_TEST_KEY`. Secret: that password.

Never change it. With another one, every friend would have to remove the app and install it again. Anyone who has it
could make updates that these phones accept, so it stays out of chats, mails and the repository. It has nothing to do with
the upload key for Google Play (see RELEASE.md).

## Each new version

A push to a pull request with the label "android-build", or to main, builds the app and tries it on an emulator. When all
of that has passed, the new version goes out by itself. Its number is 1000 and the number of that run, so it always rises.

## What a friend sees

- The first time: the browser's warning about such files, Android's question whether the browser may install apps, and
  perhaps a scan by Google Play Protect.
- Later: a line in the app, "A new version is ready", and a tap on Update. From Android 12 on, Wi-Fi updates also happen
  while the app is closed, without a tap. Android before 12, and the phones of some makers, ask each time.
- During 2027 Google starts to ask in more countries that apps from outside Google Play come from a registered developer.
  Before that reaches your friends, register the package `xyz.mahakf.keepsky.test`. A free account for a few devices is
  enough: <https://developer.android.com/developer-verification>.

An update has to be newer, be whole, and carry the same signature as the app that is there. The app checks that before it
hands the file to Android, and Android checks the signature once more.

`tools/update_proof.py` tries all of this on an emulator: a forged version is refused, one comes on a tap, one comes by
itself, and a flight and a setting are still there each time.
