import Foundation

/// The weather a flight map shows, from the airport's own report: where the plane stands until it leaves, then where it is
/// going. Fair weather shows nothing.
struct MapWeather: Equatable {
    enum Kind { case rain, snow, fog }
    var kind: Kind
    /// How hard it falls, 0 to 1.
    var amount: Double
    /// "Light rain in Chennai".
    var words: String
    var observed: Date?
    var sample = false

    /// Reports come every half hour or hour; one much older says nothing about now.
    static let tooOld: TimeInterval = 3 * 3_600

    /// The airport whose weather now matters to this flight.
    static func airport(for f: Flight, now: Date) -> AirportRef? {
        let ph = FlightClock.phase(f, at: now), to = f.divertedTo ?? f.arrival.airport
        switch ph {
        case .cancelled: return nil
        case .landed, .arrived: return now.timeIntervalSince(f.arrival.best) < 3_600 ? to : nil
        default: break
        }
        if ph.hasDeparted { return to }
        return f.departure.best.timeIntervalSince(now) < 12 * 3_600 ? f.departure.airport : nil
    }

    static func over(_ f: Flight, now: Date, reports: [String: AirportWeather]) -> MapWeather? {
        guard let a = airport(for: f, now: now) else { return nil }
        let city = a.city.isEmpty ? a.code : a.city
        // A sample flight never borrows the real weather: both would look real.
        if f.source == .demo {
            guard FlightClock.phase(f, at: now) == .enRoute else { return nil }
            return MapWeather(kind: .rain, amount: 0.65, words: String(localized: "Rain in \(city)"), sample: true)
        }
        guard let w = reports[a.code], let seen = w.observed, now.timeIntervalSince(seen) < tooOld, let r = read(w.weather) else { return nil }
        return MapWeather(kind: r.kind, amount: r.amount, words: words(r.name, city), observed: seen)
    }

    enum Name { case storm, lightSnow, snow, heavySnow, lightRain, rain, heavyRain, drizzle, fog }

    /// Reads a report's weather groups, such as "-RA BR".
    static func read(_ code: String?) -> (kind: Kind, amount: Double, name: Name)? {
        // Groups for the area around ("VC") and for earlier weather ("RE") are not what falls on the airport now.
        let groups = (code ?? "").uppercased().split(separator: " ").map(String.init).filter { !$0.hasPrefix("VC") && !$0.hasPrefix("RE") }
        func first(_ marks: String...) -> String? { marks.lazy.compactMap { m in groups.first { $0.contains(m) } }.first }
        func hard(_ g: String) -> Double { g.hasPrefix("+") ? 1 : g.hasPrefix("-") ? 0.35 : 0.65 }
        func pick(_ g: String, _ light: Name, _ mid: Name, _ heavy: Name) -> Name { g.hasPrefix("+") ? heavy : g.hasPrefix("-") ? light : mid }
        let snow = first("SN", "SG", "PL"), rain = first("RA", "GR", "GS")
        if let g = first("TS") { return (.rain, rain != nil || snow != nil ? max(0.7, hard(g)) : 0.3, .storm) }
        if let g = snow { return (.snow, hard(g), pick(g, .lightSnow, .snow, .heavySnow)) }
        if let g = rain { return (.rain, hard(g), pick(g, .lightRain, .rain, .heavyRain)) }
        if first("DZ") != nil { return (.rain, 0.2, .drizzle) }
        if first("FG") != nil { return (.fog, 0, .fog) }
        return nil
    }

    private static func words(_ n: Name, _ city: String) -> String {
        switch n {
        case .storm: return String(localized: "Thunderstorm in \(city)")
        case .lightSnow: return String(localized: "Light snow in \(city)")
        case .snow: return String(localized: "Snow in \(city)")
        case .heavySnow: return String(localized: "Heavy snow in \(city)")
        case .lightRain: return String(localized: "Light rain in \(city)")
        case .rain: return String(localized: "Rain in \(city)")
        case .heavyRain: return String(localized: "Heavy rain in \(city)")
        case .drizzle: return String(localized: "Drizzle in \(city)")
        case .fog: return String(localized: "Fog in \(city)")
        }
    }
}
