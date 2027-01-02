#!/usr/bin/env python3
"""Words the App Store version asks permission with. Run by .github/workflows/ios-release.yml before the project is made.

The App Store version has no live planes (Edition in Keepsky/Data/EnteredTimesProvider.swift), so its questions must not
mention them. Changes Config/Keepsky-Info.plist and Keepsky/InfoPlist.xcstrings in the checkout; don't commit the result.
"""
import json
import plistlib
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
WORDS = {
    "NSLocationWhenInUseUsageDescription": {
        "en": "Keepsky uses your location to work out when to leave for the airport. Apple Maps gets it for the travel time. Keepsky doesn't store it.",
        "es": "Keepsky usa tu ubicación para calcular cuándo salir hacia el aeropuerto. Mapas de Apple la recibe para el tiempo de viaje. Keepsky no la guarda.",
        "fr": "Keepsky utilise votre position pour calculer quand partir pour l'aéroport. Plans d'Apple la reçoit pour le temps de trajet. Keepsky ne la conserve pas.",
        "de": "Keepsky nutzt deinen Standort, um auszurechnen, wann du zum Flughafen losmusst. Apple Karten erhält ihn für die Reisezeit. Keepsky speichert ihn nicht.",
        "ja": "Keepskyは、空港へ出発する時刻を計算するために位置情報を使います。移動時間の計算のためAppleのマップに送られます。Keepskyは保存しません。",
        "hi": "Keepsky आपकी लोकेशन से पता करता है कि एयरपोर्ट के लिए कब निकलना है। यात्रा के समय के लिए यह Apple Maps को मिलती है। Keepsky इसे सेव नहीं करता।",
        "zh-Hans": "Keepsky 使用你的位置来计算何时出发去机场。Apple 地图会收到它以计算路程时间。Keepsky 不会保存它。",
    },
    "NSCameraUsageDescription": {
        "en": "Keepsky uses the camera to read the barcode on your boarding pass and the code that links another device. Nothing is recorded or uploaded.",
        "es": "Keepsky usa la cámara para leer el código de barras de tu tarjeta de embarque y el código que vincula otro dispositivo. No se graba ni se sube nada.",
        "fr": "Keepsky utilise l'appareil photo pour lire le code-barres de votre carte d'embarquement et le code qui associe un autre appareil. Rien n'est enregistré ni envoyé.",
        "de": "Keepsky verwendet die Kamera, um den Barcode auf deiner Bordkarte und den Code zum Verbinden eines weiteren Geräts zu lesen. Es wird nichts aufgenommen oder hochgeladen.",
        "ja": "Keepskyはカメラを、搭乗券のバーコードと、別のデバイスをつなぐコードの読み取りに使用します。録画やアップロードは一切行いません。",
        "hi": "Keepsky कैमरे से आपके बोर्डिंग पास का बारकोड और दूसरा डिवाइस जोड़ने वाला कोड पढ़ता है। कुछ भी रिकॉर्ड या अपलोड नहीं किया जाता।",
        "zh-Hans": "Keepsky 使用相机读取登机牌上的条形码和用于关联其他设备的代码。不会录制或上传任何内容。",
    },
    "NSMotionUsageDescription": {
        "en": "Keepsky uses the motion sensors to tilt your keepsake pass as you move your phone.",
        "es": "Keepsky usa los sensores de movimiento para inclinar tu pase de recuerdo cuando mueves el teléfono.",
        "fr": "Keepsky utilise les capteurs de mouvement pour incliner votre pass souvenir quand vous bougez votre téléphone.",
        "de": "Keepsky verwendet die Bewegungssensoren, um deinen Erinnerungspass zu kippen, wenn du das Telefon bewegst.",
        "ja": "Keepskyはモーションセンサーを使い、スマートフォンの動きに合わせて記念パスを傾けます。",
        "hi": "फ़ोन हिलाने पर आपके यादगार पास को झुकाने के लिए Keepsky मोशन सेंसर का उपयोग करता है।",
        "zh-Hans": "Keepsky 使用运动传感器，让纪念登机牌随手机移动而倾斜。",
    },
}


def main() -> None:
    plist_path = ROOT / "Config/Keepsky-Info.plist"
    plist = plistlib.loads(plist_path.read_bytes())
    strings_path = ROOT / "Keepsky/InfoPlist.xcstrings"
    catalog = json.loads(strings_path.read_text(encoding="utf-8"))
    for key, words in WORDS.items():
        if key not in plist or key not in catalog["strings"]:
            sys.exit(f"{key} is no longer in the app")
        plist[key] = words["en"]
        catalog["strings"][key].pop("comment", None)
        there = catalog["strings"][key]["localizations"]
        if set(there) - {"en"} != set(words) - {"en"}:
            sys.exit(f"{key}: the app's languages are {sorted(there)}")
        for language in there:
            there[language] = {"stringUnit": {"state": "translated", "value": words[language]}}
    plist_path.write_bytes(plistlib.dumps(plist, sort_keys=False))
    strings_path.write_text(json.dumps(catalog, ensure_ascii=False, indent=2), encoding="utf-8")
    for path in (plist_path, strings_path):
        for name in ("adsb", "OpenSky", "sky view"):
            if name in path.read_text(encoding="utf-8"):
                sys.exit(f"{path.name} still mentions {name}")


if __name__ == "__main__":
    main()
