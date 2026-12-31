package app.keepsky.core.data

data class Airline(
    val iata: String,
    /** Empty when none is known. */
    val icao: String,
    val name: String,
    /** ISO 3166 alpha-2 code of its home. */
    val country: String,
)

/** Major airlines: codes, name and home country. Facts only, no logos. The iPhone app's table, checked December 2026. */
object AirlineDirectory {
    val all: List<Airline> by lazy {
        table.trimIndent().lines().map { line ->
            val (iata, icao, country, name) = line.split(' ', limit = 4)
            Airline(iata, if (icao == "-") "" else icao, name, country)
        }
    }

    private val byCode: Map<String, Airline> by lazy { (all.filter { it.icao.isNotEmpty() }.associateBy { it.icao }) + all.associateBy { it.iata } }

    /** By the two or three letter code in front of a flight number. */
    fun airline(code: String): Airline? = byCode[code.trim().uppercase()]

    private const val table = """
        3L ADY AE Air Arabia Abu Dhabi
        3U CSC CN Sichuan Airlines
        4Y OCN DE Discover Airlines
        5J CEB PH Cebu Pacific
        6E IGO IN IndiGo
        9I LLR IN Alliance Air
        A3 AEE GR Aegean Airlines
        AA AAL US American Airlines
        AC ACA CA Air Canada
        AD AZU BR Azul Brazilian Airlines
        AF AFR FR Air France
        AH DAH DZ Air Algérie
        AI AIC IN Air India
        AK AXM MY AirAsia
        AM AMX MX Aeroméxico
        AR ARG AR Aerolíneas Argentinas
        AS ASA US Alaska Airlines
        AT RAM MA Royal Air Maroc
        AV AVA CO Avianca
        AY FIN FI Finnair
        AZ ITY IT ITA Airways
        B2 BRU BY Belavia
        B6 JBU US JetBlue
        BA BAW GB British Airways
        BF FBU FR French Bee
        BG BBC BD Biman Bangladesh Airlines
        BI RBA BN Royal Brunei Airlines
        BR EVA TW EVA Air
        BT BTI LV airBaltic
        BW BWA TT Caribbean Airlines
        BY TOM GB TUI Airways
        CA CCA CN Air China
        CI CAL TW China Airlines
        CM CMP PA Copa Airlines
        CU CUB CU Cubana
        CX CPA HK Cathay Pacific
        CZ CSN CN China Southern Airlines
        D7 XAX MY AirAsia X
        DE CFG DE Condor
        DL DAL US Delta Air Lines
        DT DTA AO TAAG Angola Airlines
        DY NOZ NO Norwegian
        EI EIN IE Aer Lingus
        EK UAE AE Emirates
        EN DLA IT Air Dolomiti
        ET ETH ET Ethiopian Airlines
        EW EWG DE Eurowings
        EY ETD AE Etihad Airways
        F3 FAD SA flyadeal
        F9 FFT US Frontier Airlines
        FA SFR ZA FlySafair
        FD AIQ TH Thai AirAsia
        FI ICE IS Icelandair
        FJ FJI FJ Fiji Airways
        FR RYR IE Ryanair
        FZ FDB AE flydubai
        G3 GLO BR GOL Linhas Aéreas
        G4 AAY US Allegiant Air
        G9 ABY AE Air Arabia
        GA GIA ID Garuda Indonesia
        GF GFA BH Gulf Air
        H2 SKU CL Sky Airline
        HA HAL US Hawaiian Airlines
        HU CHH CN Hainan Airlines
        HV TRA NL Transavia
        HY UZB UZ Uzbekistan Airways
        IA IAW IQ Iraqi Airways
        IB IBE ES Iberia
        IC - IN Fly91
        ID BTK ID Batik Air
        IR IRA IR Iran Air
        IX AXB IN Air India Express
        J2 AHY AZ Azerbaijan Airlines
        J9 JZR KW Jazeera Airways
        JA JAT CL JetSMART
        JL JAL JP Japan Airlines
        JQ JST AU Jetstar Airways
        JT LNI ID Lion Air
        JU ASL RS Air Serbia
        K6 KHV KH Cambodia Angkor Air
        KC KZR KZ Air Astana
        KE KAL KR Korean Air
        KL KLM NL KLM
        KM KMM MT KM Malta Airlines
        KQ KQA KE Kenya Airways
        KU KAC KW Kuwait Airways
        LA LAN CL LATAM Airlines
        LG LGL LU Luxair
        LH DLH DE Lufthansa
        LM LOG GB Loganair
        LO LOT PL LOT Polish Airlines
        LS EXS GB Jet2
        LX SWR CH Swiss
        LY ELY IL El Al
        ME MEA LB Middle East Airlines
        MH MAS MY Malaysia Airlines
        MK MAU MU Air Mauritius
        MM APJ JP Peach Aviation
        MS MSR EG EgyptAir
        MU CES CN China Eastern Airlines
        MX MNX US Breeze Airways
        NH ANA JP All Nippon Airways
        NK NKS US Spirit Airlines
        NZ ANZ NZ Air New Zealand
        OD MXD MY Batik Air Malaysia
        OG PTR IS Play
        OM MGL MN MIAT Mongolian Airlines
        OS AUA AT Austrian Airlines
        OU CTN HR Croatia Airlines
        OV OMS OM SalamAir
        OZ AAR KR Asiana Airlines
        P4 APK NG Air Peace
        PC PGT TR Pegasus Airlines
        PD POE CA Porter Airlines
        PG BKP TH Bangkok Airways
        PK PIA PK Pakistan International Airlines
        PR PAL PH Philippine Airlines
        QF QFA AU Qantas
        QH BAV VN Bamboo Airways
        QP AKJ IN Akasa Air
        QR QTR QA Qatar Airways
        QS TVS CZ Smartwings
        QV LAO LA Lao Airlines
        QZ AWQ ID Indonesia AirAsia
        RA RNA NP Nepal Airlines
        RJ RJA JO Royal Jordanian
        RO ROT RO Tarom
        RX RXI SA Riyadh Air
        S5 SDG IN Star Air
        S7 SBI RU S7 Airlines
        SA SAA ZA South African Airways
        SG SEJ IN SpiceJet
        SK SAS SE Scandinavian Airlines
        SL TLM TH Thai Lion Air
        SM SMC EG Air Cairo
        SN BEL BE Brussels Airlines
        SQ SIA SG Singapore Airlines
        SS CRL FR Corsair
        SU AFL RU Aeroflot
        SV SVA SA Saudia
        SY SCX US Sun Country Airlines
        TC ATC TZ Air Tanzania
        TG THA TH Thai Airways
        TK THY TR Turkish Airlines
        TO TVF FR Transavia France
        TP TAP PT TAP Air Portugal
        TR TGW SG Scoot
        TS TSC CA Air Transat
        TU TAR TN Tunisair
        U2 EZY GB easyJet
        UA UAL US United Airlines
        UL ALK LK SriLankan Airlines
        UO HKE HK HK Express
        UX AEA ES Air Europa
        V7 VOE ES Volotea
        VA VOZ AU Virgin Australia
        VB VIV MX Viva Aerobus
        VJ VJC VN VietJet Air
        VN HVN VN Vietnam Airlines
        VS VIR GB Virgin Atlantic
        VY VLG ES Vueling
        VZ TVJ TH Thai Vietjet Air
        W5 IRM IR Mahan Air
        W6 WZZ HU Wizz Air
        WB RWD RW RwandAir
        WF WIF NO Widerøe
        WK EDW CH Edelweiss Air
        WN SWA US Southwest Airlines
        WS WJA CA WestJet
        WY OMA OM Oman Air
        XP VXP US Avelo Airlines
        XQ SXS TR SunExpress
        XY KNE SA flynas
        Y4 VOI MX Volaris
    """
}
