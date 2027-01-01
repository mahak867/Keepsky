import Foundation

/// No flight-data key: Keepsky shows the times someone entered or imported, and looks nothing up. It never makes
/// anything up for a real flight: no times, gates, boards or delays. The demo trip has a source of its own (DemoProvider).
struct EnteredTimesProvider: FlightDataProvider {
    let displayName = "You"
    var isDemo: Bool { false }
    var looksThingsUp: Bool { false }

    func flights(number: String, day: DateComponents) async throws -> [Flight] { throw NetError.notFound }
    func refresh(_ flight: Flight) async throws -> Flight { throw NetError.notFound }
    func inbound(for flight: Flight) async throws -> InboundLeg? { nil }
    func aircraft(registration: String) async throws -> AircraftInfo? { nil }
    func airportDelays(_ airport: AirportRef) async throws -> AirportDelayStats? { nil }
    func board(_ airport: AirportRef, from: Date, hours: Int) async throws -> AirportBoard { throw NetError.notFound }
}

/// Which version of the app this is. The one built for the App Store (.github/workflows/ios-release.yml sets
/// KEEPSKY_STORE) leaves out what its data's owners haven't agreed to in writing. That is decided when it is built: there is
/// no switch for it in the app or on the server, because App Review guideline 2.5.19 forbids sleeping features.
enum Edition {
    static var isStore: Bool {
        #if KEEPSKY_STORE
        return !marker.isEmpty
        #elseif DEBUG
        return UserDefaults.standard.string(forKey: "keepsky.edition") == "store"
        #else
        return false
        #endif
    }

    #if KEEPSKY_STORE
    /// Found in the built app by the release workflow, which refuses to upload one without it.
    static let marker = "keepsky-edition-store"
    #endif
}

/// Live plane positions near you and on the map (adsb.fi, adsb.lol, OpenSky) and the look-up of those planes (adsbdb).
/// The App Store version has none of it until adsb.fi and OpenSky have agreed in writing (docs/DATA-SOURCES.md). Bringing it
/// back is an update that Apple reviews, with the privacy policy, location question, store words and App Privacy answers.
enum LivePlanes {
    static var allowed: Bool { !Edition.isStore }
}

/// Whether someone can add a flight-data key of their own, and the sentence that says what it is for.
enum OwnKey {
    static let allowed = true

    static func hint(after text: String) -> String {
        guard allowed else { return text }
        return text + " " + String(localized: "With your own free flight-data key (Settings > Flight data), Keepsky looks up times, gates and delays.")
    }
}

/// Aircraft photos come as an address and a name, without a licence, so they are neither asked for nor shown.
enum AircraftPhotos {
    static let permitted = false
}
