package app.keepsky.core.travel

import app.keepsky.core.i18n.Languages
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import java.time.Duration
import java.time.Instant
import java.util.Locale

/** Six things to say in the first hour in another country, in the language most people there would understand. Kept in the app, so it works without a connection. */
object Phrasebook {
    enum class Phrase { Bags, Taxi, Train, Connection, LostBag, Thanks;
        val own: String
            get() = when (this) {
                Bags -> tr("Where is baggage claim?")
                Taxi -> tr("Please take me to this address by taxi.")
                Train -> tr("Where is the train to the city?")
                Connection -> tr("I have a connecting flight")
                LostBag -> tr("My bag didn't arrive")
                Thanks -> tr("Thank you")
            }
    }

    /** Where several languages are official, the one that serves a visitor best at the airport and in a taxi. English-speaking countries aren't here. */
    private val byCountry: Map<String, String> = buildMap {
        fun say(language: String, vararg countries: String) = countries.forEach { all -> all.split(' ').forEach { put(it, language) } }
        say("ja", "JP"); say("ko", "KR"); say("zh-Hans", "CN"); say("zh-Hant", "TW HK MO"); say("th", "TH"); say("vi", "VN"); say("id", "ID"); say("ms", "MY BN"); say("hi", "IN")
        say("ar", "AE SA QA KW BH OM JO LB IQ SY YE EG LY TN DZ MA SD MR"); say("he", "IL"); say("tr", "TR")
        say("fr", "FR MC LU HT GF GP MQ RE YT MG KM SN CI CM CD CG GA ML BF NE TG BJ GN TD CF DJ BI PF NC MU"); say("nl", "NL BE SR CW AW BQ"); say("de", "DE AT CH LI")
        say("es", "ES AD PR MX GT HN SV NI CR PA CU DO CO VE EC PE BO CL AR UY PY GQ"); say("pt", "PT BR AO MZ CV GW ST TL"); say("it", "IT SM VA"); say("el", "GR CY")
        say("pl", "PL"); say("cs", "CZ"); say("hu", "HU"); say("ro", "RO MD"); say("hr", "HR"); say("ru", "RU BY KZ KG"); say("uk", "UA")
        say("da", "DK FO GL"); say("nb", "NO"); say("sv", "SE"); say("fi", "FI")
    }

    /** Bags, taxi, train, connection, lost bag, thanks. */
    private val said: Map<String, List<String>> = """
        ja|手荷物受取所はどこですか？|タクシーでこの住所までお願いします。|市内へ行く電車はどこですか？|乗り継ぎ便があります。|荷物が届きませんでした。|ありがとうございます。
        ko|수하물 찾는 곳이 어디예요?|택시로 이 주소까지 가 주세요.|시내로 가는 열차는 어디에서 타나요?|환승 항공편이 있어요.|제 가방이 도착하지 않았어요.|감사합니다.
        zh-Hans|请问行李提取处在哪里？|请送我到这个地址。|去市区的火车在哪里坐？|我要转机。|我的行李没有到。|谢谢。
        zh-Hant|請問行李提領處在哪裡？|請載我到這個地址。|往市區的火車在哪裡搭？|我要轉機。|我的行李沒有到。|謝謝。
        th|รับกระเป๋าที่ไหน|ช่วยพาไปตามที่อยู่นี้ด้วย|รถไฟเข้าเมืองอยู่ที่ไหน|ฉันต้องต่อเครื่อง|กระเป๋าของฉันมาไม่ถึง|ขอบคุณ
        vi|Nơi nhận hành lý ở đâu?|Làm ơn chở tôi đến địa chỉ này.|Tàu vào thành phố ở đâu?|Tôi có chuyến bay nối chuyến.|Hành lý của tôi chưa đến.|Cảm ơn.
        id|Di mana tempat pengambilan bagasi?|Tolong antar saya ke alamat ini.|Di mana kereta ke kota?|Saya ada penerbangan lanjutan.|Bagasi saya tidak sampai.|Terima kasih.
        ms|Di mana tempat tuntutan bagasi?|Tolong bawa saya ke alamat ini.|Di mana kereta api ke bandar?|Saya ada penerbangan sambungan.|Beg saya tidak sampai.|Terima kasih.
        hi|सामान कहाँ मिलेगा?|कृपया मुझे टैक्सी से इस पते पर ले चलिए।|शहर जाने वाली ट्रेन कहाँ मिलेगी?|मेरी कनेक्टिंग फ़्लाइट है।|मेरा बैग नहीं आया।|धन्यवाद।
        ar|أين مكان استلام الأمتعة؟|من فضلك أوصلني إلى هذا العنوان.|أين القطار إلى المدينة؟|لدي رحلة متابعة.|لم تصل حقيبتي.|شكرًا.
        he|איפה איסוף המזוודות?|בבקשה לכתובת הזאת.|איפה הרכבת לעיר?|יש לי טיסת המשך.|המזוודה שלי לא הגיעה.|תודה.
        tr|Bagaj teslim yeri nerede?|Lütfen beni bu adrese götürün.|Şehre giden tren nerede?|Aktarmalı uçuşum var.|Bavulum gelmedi.|Teşekkür ederim.
        fr|Où récupère-t-on les bagages ?|Conduisez-moi à cette adresse, s'il vous plaît.|Où est le train pour le centre-ville ?|J'ai une correspondance.|Ma valise n'est pas arrivée.|Merci.
        nl|Waar is de bagageband?|Kunt u mij naar dit adres brengen?|Waar is de trein naar de stad?|Ik heb een aansluitende vlucht.|Mijn koffer is niet aangekomen.|Dank u wel.
        de|Wo ist die Gepäckausgabe?|Bitte bringen Sie mich zu dieser Adresse.|Wo fährt der Zug in die Stadt?|Ich habe einen Anschlussflug.|Mein Koffer ist nicht angekommen.|Danke.
        es|¿Dónde se recogen las maletas?|Lléveme a esta dirección, por favor.|¿Dónde está el tren al centro?|Tengo un vuelo de conexión.|Mi maleta no ha llegado.|Gracias.
        pt|Onde fica a recolha de bagagem?|Por favor, leve-me a este endereço.|Onde fica o comboio para o centro?|Tenho um voo de ligação.|A minha mala não chegou.|Obrigado.
        pt-BR|Onde fica a esteira de bagagens?|Por favor, me leve a este endereço.|Onde fica o trem para o centro?|Tenho um voo de conexão.|Minha mala não chegou.|Obrigado.
        it|Dov'è il ritiro bagagli?|Mi porti a questo indirizzo, per favore.|Dov'è il treno per il centro?|Ho un volo in coincidenza.|La mia valigia non è arrivata.|Grazie.
        el|Πού είναι η παραλαβή αποσκευών;|Παρακαλώ πηγαίνετέ με σε αυτή τη διεύθυνση.|Πού είναι το τρένο για το κέντρο;|Έχω πτήση ανταπόκρισης.|Η βαλίτσα μου δεν έφτασε.|Ευχαριστώ.
        pl|Gdzie jest odbiór bagażu?|Proszę zawieźć mnie pod ten adres.|Gdzie jest pociąg do centrum?|Mam lot z przesiadką.|Moja walizka nie dotarła.|Dziękuję.
        cs|Kde je výdej zavazadel?|Odvezte mě prosím na tuto adresu.|Kde je vlak do centra?|Mám navazující let.|Můj kufr nedorazil.|Děkuji.
        hu|Hol van a poggyászkiadó?|Kérem, vigyen erre a címre.|Hol van a vonat a városba?|Csatlakozó járatom van.|Nem érkezett meg a bőröndöm.|Köszönöm.
        ro|Unde se ridică bagajele?|Vă rog să mă duceți la această adresă.|Unde este trenul spre centru?|Am un zbor de legătură.|Valiza mea nu a ajuns.|Mulțumesc.
        hr|Gdje je preuzimanje prtljage?|Molim vas, odvezite me na ovu adresu.|Gdje je vlak za centar?|Imam povezani let.|Moj kovčeg nije stigao.|Hvala.
        ru|Где получить багаж?|Отвезите меня, пожалуйста, по этому адресу.|Где поезд в город?|У меня стыковочный рейс.|Мой чемодан не прилетел.|Спасибо.
        uk|Де отримати багаж?|Відвезіть мене, будь ласка, за цією адресою.|Де потяг до міста?|У мене стиковий рейс.|Моя валіза не прилетіла.|Дякую.
        da|Hvor er bagageudleveringen?|Vær venlig at køre mig til denne adresse.|Hvor er toget til byen?|Jeg har et videregående fly.|Min kuffert er ikke kommet.|Tak.
        nb|Hvor er bagasjeutleveringen?|Kan du kjøre meg til denne adressen?|Hvor er toget til byen?|Jeg har et videregående fly.|Kofferten min har ikke kommet.|Takk.
        sv|Var är bagageutlämningen?|Kan du köra mig till den här adressen?|Var är tåget till stan?|Jag har ett anslutningsflyg.|Min väska har inte kommit.|Tack.
        fi|Missä on matkatavaroiden nouto?|Veisittekö minut tähän osoitteeseen?|Missä on juna keskustaan?|Minulla on jatkolento.|Laukkuni ei saapunut.|Kiitos.
    """.trim().lines().associate { line -> line.trim().split('|').let { it[0] to it.drop(1) } }

    val languages: Set<String> get() = said.keys

    fun phrase(language: String, p: Phrase): String? = said[language]?.getOrNull(p.ordinal)

    private fun base(language: String) = language.substringBefore('-').substringBefore('_').lowercase(Locale.ROOT)

    /** The language to speak where this flight lands. Null for a trip within one country, a language you read, one that isn't here, and a flight that landed more than a day ago. */
    fun language(f: Flight, now: Instant, yours: List<String> = listOf(Languages.locale.language, Locale.getDefault().language)): String? {
        if (f.isFriend || f.phase == FlightPhase.Cancelled || f.arrival.best < now - Duration.ofHours(24)) return null
        val to = Countries.code((f.divertedTo ?: f.arrival.airport).country) ?: return null
        if (Countries.code(f.departure.airport.country) == to) return null
        val language = (if (to == "BR") "pt-BR" else byCountry[to]) ?: return null
        return language.takeIf { l -> yours.none { base(it) == base(l) || base(it) == "no" && l == "nb" } }
    }

    /** "Japanese", in the reader's words. */
    fun name(language: String): String = Locale.forLanguageTag(language).getDisplayName(Languages.locale).replaceFirstChar { it.titlecase(Languages.locale) }
}
