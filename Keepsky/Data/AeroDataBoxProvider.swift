import Foundation

/// Live flight data from AeroDataBox: schedules, revised times, gates, terminals, baggage belts, aircraft and boards.
/// Asked through the Keepsky server (backend/src/lookup.ts), which holds the key, shares answers between people and keeps
/// the month's plan whole. So an answer can be a little old: every one comes with the time it was fetched, and that time is
/// what the app shows.
struct AeroDataBoxProvider: FlightDataProvider {
    let server: URL
    /// This device's own random key for lookups (`LookupKey`). It is not the feed's key or the sync key, so lookups can't
    /// be matched to posts or to synced flights.
    let token: String
    var displayName: String { "AeroDataBox" }
    var isDemo: Bool { false }

    struct Answer {
        var data: Any
        var fetchedAt: Date
    }

    /// One question to the server, such as "flights/BA117/2027-02-03". An answer is used again until the server would
    /// ask for a new one.
    func ask(_ question: String) async throws -> Answer {
        let url = server.appendingPathComponent("v1/lookup/" + question)
        if let kept = await LookupMemory.shared.answer(url) { return try Self.read(kept) }
        do {
            let data = try await HTTP.get(url, headers: ["Authorization": "Bearer " + token])
            let answer = try Self.read(data)
            await LookupMemory.shared.keep(data, for: url)
            return answer
        } catch NetError.http(let code, let body) {
            let error = LookupRefusal.error(status: code, body: body, now: .now)
            if case .lookupsOff = error { LookupRefusal.offUntil = Date().addingTimeInterval(3600) }
            throw error
        }
    }

    static func read(_ data: Data) throws -> Answer {
        guard let j = try? JSONSerialization.jsonObject(with: data) as? JSONDict, let inner = j["data"], let at = j.num("fetchedAt") else {
            throw NetError.decoding("lookup")
        }
        return Answer(data: inner, fetchedAt: Date(timeIntervalSince1970: at))
    }

    private static func dayString(_ d: DateComponents) -> String {
        String(format: "%04d-%02d-%02d", d.year ?? 2000, d.month ?? 1, d.day ?? 1)
    }

    // MARK: Flights

    func flights(number: String, day: DateComponents) async throws -> [Flight] {
        let answer = try await ask("flights/\(FlightNumber.compact(number).urlCode)/\(Self.dayString(day))")
        let items = (answer.data as? [JSONDict]) ?? ((answer.data as? JSONDict).map { [$0] } ?? [])
        let flights = items.compactMap { Self.parseFlight($0, at: answer.fetchedAt) }
        if flights.isEmpty { throw NetError.notFound }
        return flights
    }

    func refresh(_ flight: Flight) async throws -> Flight {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = flight.departure.airport.timeZone
        let day = cal.dateComponents([.year, .month, .day], from: flight.departure.scheduled)
        // Track the operating flight when the number the user entered is a codeshare.
        let lookupNumber = flight.operatingNumber ?? flight.number
        let candidates: [Flight]
        do { candidates = try await flights(number: lookupNumber, day: day) }
        catch NetError.notFound where lookupNumber != flight.number { candidates = try await flights(number: flight.number, day: day) }
        guard let first = candidates.min(by: { score($0, flight) < score($1, flight) }) else { throw NetError.notFound }

        var data = first
        var operating: String?
        var verified: Bool?
        if FlightNumber.compact(first.number) != FlightNumber.compact(flight.number) {
            // We asked for the operating number directly.
            operating = first.number
            verified = true
        } else if first.isCodeshared == true {
            if let op = first.operatingNumber, FlightNumber.compact(op) != FlightNumber.compact(first.number),
               let legs = try? await flights(number: op, day: day), let leg = legs.min(by: { score($0, flight) < score($1, flight) }) {
                data = leg
                operating = leg.number
                verified = true
            } else {
                operating = first.operatingNumber
                verified = false
            }
        } else if first.isCodeshared == false {
            verified = true
        }
        let marketing = Set((flight.marketingNumbers ?? []) + (first.marketingNumbers ?? []) + (data.marketingNumbers ?? []))
        var m = data
        m.number = flight.number
        m.operatingNumber = operating.map(FlightNumber.display)
        m.isCodeshared = operating != nil ? true : first.isCodeshared
        m.operatingVerified = verified
        let others = marketing.subtracting([flight.number, operating ?? ""]).sorted()
        m.marketingNumbers = others.isEmpty ? nil : others
        return m
    }

    /// Prefers the same origin and destination, then the closest scheduled time. This picks the right leg of a multi-leg number.
    private func score(_ a: Flight, _ b: Flight) -> Double {
        var s = abs(a.departure.scheduled.timeIntervalSince(b.departure.scheduled))
        if a.departure.airport.code != b.departure.airport.code { s += 1e8 }
        if a.arrival.airport.code != b.arrival.airport.code && a.arrival.airport.code != b.divertedTo?.code { s += 1e6 }
        return s
    }

    func inbound(for flight: Flight) async throws -> InboundLeg? {
        guard let reg = flight.aircraft?.registration, !reg.isEmpty else { return nil }
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = flight.departure.airport.timeZone
        var legs: [Flight] = []
        for offset in [0, -1] {
            guard let d = cal.date(byAdding: .day, value: offset, to: flight.departure.scheduled) else { continue }
            let day = cal.dateComponents([.year, .month, .day], from: d)
            if let answer = try? await ask("plane/\(reg.urlCode)/\(Self.dayString(day))") {
                legs += ((answer.data as? [JSONDict]) ?? []).compactMap { Self.parseFlight($0, at: answer.fetchedAt) }
            }
            if legs.contains(where: { isInbound($0, to: flight) }) { break }
        }
        guard let prev = legs.filter({ isInbound($0, to: flight) }).max(by: { $0.arrival.scheduled < $1.arrival.scheduled }) else { return nil }
        var leg = InboundLeg(number: prev.number, from: prev.departure.airport, departure: prev.departure.best,
                             departureScheduled: prev.departure.scheduled, arrival: prev.arrival.best,
                             arrivalScheduled: prev.arrival.scheduled, phase: prev.phase, position: prev.position)
        // The plane's earlier flights come with the same lookup, so they cost nothing extra.
        leg.earlier = PlaneDay.earlierLegs(legs, before: prev)
        return leg
    }

    private func isInbound(_ leg: Flight, to f: Flight) -> Bool {
        leg.arrival.airport.code == f.departure.airport.code
            && leg.arrival.scheduled < f.departure.scheduled
            && f.departure.scheduled.timeIntervalSince(leg.arrival.scheduled) < 20 * 3600
            && FlightNumber.compact(leg.number) != FlightNumber.compact(f.number)
    }

    // MARK: Aircraft

    func aircraft(registration: String) async throws -> AircraftInfo? {
        guard let j = try await ask("aircraft/\(registration.urlCode)").data as? JSONDict else { return nil }
        var a = AircraftInfo()
        a.registration = j.str("reg")
        a.icao24 = j.str("hexIcao")?.lowercased()
        a.model = j.str("typeName") ?? j.str("model")
        a.typeCode = j.str("modelCode") ?? j.str("icaoCode")
        a.ageYears = j.num("ageYears")
        a.firstFlight = DateParse.parse(j.str("firstFlightDate").map { $0 + "T00:00:00Z" })
        a.deliveryDate = DateParse.parse(j.str("deliveryDate").map { $0 + "T00:00:00Z" })
        a.seats = j.num("numSeats").map { Int($0) }
        if let n = j.num("numEngines"), let t = j.str("engineType") { a.engines = "\(Int(n)) × \(t.lowercased())" }
        a.operatorName = j.str("airlineName")
        return a
    }

    // MARK: Airports

    /// Not asked for: one airport's delay figures cost as much as three flights, and the month's plan is for flights.
    func airportDelays(_ airport: AirportRef) async throws -> AirportDelayStats? { nil }

    /// The server gives 12 hours from a whole local hour, the same for everyone who looks in that hour.
    func board(_ airport: AirportRef, from: Date, hours: Int) async throws -> AirportBoard {
        let hour = DateParse.localMinute(from, tz: airport.timeZone).prefix(13)
        guard let j = try await ask("board/\(airport.iata.urlCode)/\(hour)").data as? JSONDict else { return AirportBoard(departures: [], arrivals: []) }
        let end = from.addingTimeInterval(Double(hours) * 3600)
        func rows(_ key: String) -> [BoardRow] { j.arr(key).compactMap(Self.parseBoardRow).filter { $0.best >= from.addingTimeInterval(-3600) && $0.scheduled < end } }
        return AirportBoard(departures: rows("departures"), arrivals: rows("arrivals"))
    }

    /// The last days of this number, in one question.
    func history(of flight: Flight, days: Int) async -> [Flight] {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = flight.departure.airport.timeZone
        let last = min(flight.departure.scheduled, Date())
        guard let to = cal.date(byAdding: .day, value: -1, to: last), let from = cal.date(byAdding: .day, value: -min(max(days, 1), 7), to: last) else { return [] }
        let day = { (d: Date) in Self.dayString(cal.dateComponents([.year, .month, .day], from: d)) }
        guard let answer = try? await ask("history/\(FlightNumber.compact(flight.number).urlCode)/\(day(from))/\(day(to))") else { return [] }
        return ((answer.data as? [JSONDict]) ?? []).compactMap { Self.parseFlight($0, at: answer.fetchedAt) }
            .filter { $0.departure.airport.code == flight.departure.airport.code }
            .sorted { $0.departure.scheduled > $1.departure.scheduled }
    }

    // MARK: Parsing

    static func time(_ e: JSONDict, _ key: String) -> Date? {
        if let d = e.dict(key) { return DateParse.parse(d.str("utc")) ?? DateParse.parse(d.str("local")) }
        return DateParse.parse(e.str(key + "Utc")) ?? DateParse.parse(e.str(key + "Local"))
    }

    static func airport(_ a: JSONDict?) -> AirportRef {
        guard let a else { return .unknown }
        return AirportDatabase.shared.resolve(iata: a.str("iata"), icao: a.str("icao"), name: a.str("name"),
                                              city: a.str("municipalityName") ?? a.str("shortName"), countryCode: a.str("countryCode"),
                                              lat: a.dict("location")?.num("lat"), lon: a.dict("location")?.num("lon"), tz: a.str("timeZone"))
    }

    static func phase(_ status: String?) -> FlightPhase {
        switch (status ?? "").lowercased() {
        case "expected", "delayed", "unknown", "": return .scheduled
        case "checkin": return .checkIn
        case "boarding": return .boarding
        case "gateclosed": return .gateClosed
        case "departed": return .taxiOut
        case "enroute", "approaching": return .enRoute
        case "arrived": return .arrived
        case "canceled", "cancelled", "canceleduncertain": return .cancelled
        case "diverted": return .diverted
        default: return .scheduled
        }
    }

    static func parseFlight(_ j: JSONDict) -> Flight? { parseFlight(j, at: .now) }

    /// `at` is when the answer was fetched, which is how old its facts are.
    static func parseFlight(_ j: JSONDict, at fetchedAt: Date) -> Flight? {
        guard let d = j.dict("departure"), let a = j.dict("arrival") else { return nil }
        let depAirport = airport(d.dict("airport")), arrAirport = airport(a.dict("airport"))
        guard let depSched = time(d, "scheduledTime") ?? time(d, "revisedTime") else { return nil }
        let km = j.dict("greatCircleDistance")?.num("km") ?? GeoMath.distanceKm(depAirport.coordinate, arrAirport.coordinate)
        let arrSched = time(a, "scheduledTime") ?? depSched.addingTimeInterval(Double(GeoMath.typicalBlockMinutes(distanceKm: km)) * 60)
        let ph = phase(j.str("status"))

        func endpoint(_ e: JSONDict, _ ap: AirportRef, _ sched: Date, departed: Bool) -> FlightEndpoint {
            let revised = time(e, "revisedTime") ?? time(e, "predictedTime")
            // Only a time in the past can be an actual; an estimate for later is never labelled actual.
            let actual = departed ? revised.flatMap { $0 <= Date().addingTimeInterval(120) ? $0 : nil } : nil
            return FlightEndpoint(airport: ap, scheduled: sched, revised: revised, actual: actual,
                                  runway: time(e, "runwayTime"), terminal: e.str("terminal"), gate: e.str("gate"),
                                  baggageBelt: e.str("baggageBelt"), checkInDesk: e.str("checkInDesk"), runwayName: e.str("runway"))
        }

        var f = Flight(number: FlightNumber.display(j.str("number") ?? "??"),
                       airlineName: j.dict("airline")?.str("name") ?? "",
                       airlineIATA: j.dict("airline")?.str("iata") ?? FlightNumber.parse(j.str("number") ?? "")?.airline ?? "",
                       departure: endpoint(d, depAirport, depSched, departed: ph.hasDeparted),
                       arrival: endpoint(a, arrAirport, arrSched, departed: ph == .arrived))
        f.callsign = j.str("callSign")
        f.phase = ph
        f.phaseIsReported = true
        f.source = .live
        f.lastUpdated = fetchedAt
        parseCodeshare(j, into: &f)
        if let ac = j.dict("aircraft") {
            var info = AircraftInfo()
            info.registration = ac.str("reg")
            info.icao24 = ac.str("modeS")?.lowercased()
            info.model = ac.str("model")
            f.aircraft = info
        }
        if let loc = j.dict("location"), let lat = loc.num("lat"), let lon = loc.num("lon") {
            f.position = LivePosition(lat: lat, lon: lon, altitudeFt: loc.dict("altitude")?.num("feet"),
                                      groundSpeedKt: loc.dict("groundSpeed")?.num("kt"), trackDeg: loc.dict("trueTrack")?.num("deg"),
                                      verticalRateFpm: nil, onGround: false,
                                      reportedAt: DateParse.parse(loc.str("reportedAtUtc")) ?? .now, source: "AeroDataBox")
        }
        Provenance.stampProvided(&f, source: "AeroDataBox", at: fetchedAt)
        return f
    }

    /// Reads the codeshare status and, where the API exposes them, the operating and marketing numbers.
    static func parseCodeshare(_ j: JSONDict, into f: inout Flight) {
        switch (j.str("codeshareStatus") ?? "").lowercased() {
        case "iscodeshared": f.isCodeshared = true
        case "isoperator": f.isCodeshared = false
        default: break
        }
        func number(_ d: JSONDict) -> String? {
            guard let raw = d.str("flightNumber") ?? d.str("number") else { return nil }
            if raw.contains(where: \.isLetter) { return FlightNumber.display(raw) }
            guard let iata = d.dict("airline")?.str("iata") ?? d.str("airlineIata") ?? d.str("iata") else { return nil }
            return FlightNumber.display(iata + raw)
        }
        let own = FlightNumber.compact(f.number)
        for key in ["operatingFlight", "operatedBy", "operator", "codeshareOperator"] {
            if let d = j.dict(key), let n = number(d), FlightNumber.compact(n) != own { f.operatingNumber = n; break }
            if let s = j[key] as? String, FlightNumber.parse(s) != nil, FlightNumber.compact(s) != own { f.operatingNumber = FlightNumber.display(s); break }
        }
        var marketing: [String] = []
        for key in ["codeshared", "codeshares", "marketingFlights"] {
            if let list = j[key] as? [JSONDict] { marketing += list.compactMap(number) }
            else if let d = j.dict(key), let n = number(d) { marketing.append(n) }
        }
        marketing = marketing.filter { FlightNumber.compact($0) != own && $0 != f.operatingNumber }
        if !marketing.isEmpty { f.marketingNumbers = Array(Set(marketing)).sorted() }
    }

    static func parseBoardRow(_ j: JSONDict) -> BoardRow? {
        guard let m = j.dict("movement"), let sched = time(m, "scheduledTime") else { return nil }
        return BoardRow(number: FlightNumber.display(j.str("number") ?? "??"), airline: j.dict("airline")?.str("name") ?? "",
                        other: airport(m.dict("airport")), scheduled: sched, revised: time(m, "revisedTime"),
                        status: j.str("status") ?? "", terminal: m.str("terminal"), gate: m.str("gate"),
                        aircraft: j.dict("aircraft")?.str("model"))
    }
}

// MARK: - Asking the server

/// This device's own key for lookups: 32 random bytes, made on the first one. The server keeps only a hash of it, beside a
/// count, so that one device can't use up everybody's lookups.
enum LookupKey {
    static let keychainKey = "lookup.deviceKey"

    nonisolated(unsafe) private static var known: String?

    static var token: String {
        if let known { return known }
        if let t = Keychain.get(keychainKey), t.count == 64 {
            known = t
            return t
        }
        var random = SystemRandomNumberGenerator()
        let t = (0..<32).map { _ in String(format: "%02x", UInt8.random(in: 0...255, using: &random)) }.joined()
        Keychain.set(t, for: keychainKey)
        known = t
        return t
    }
}

/// Answers kept in memory until the time the server named, so that reopening a flight asks nothing.
actor LookupMemory {
    static let shared = LookupMemory()
    private var kept: [URL: (data: Data, until: Date)] = [:]

    func answer(_ url: URL, now: Date = .now) -> Data? {
        guard let k = kept[url], k.until > now else { return nil }
        return k.data
    }

    func keep(_ data: Data, for url: URL, now: Date = .now) {
        guard let j = try? JSONSerialization.jsonObject(with: data) as? JSONDict, let until = j.num("freshUntil") else { return }
        if kept.count > 60 { kept = kept.filter { $0.value.until > now } }
        kept[url] = (data, Date(timeIntervalSince1970: until))
    }
}

/// What the server answers when it won't look something up.
enum LookupRefusal {
    /// Set when this server has no lookups: until then the app goes straight to typing the times in.
    nonisolated(unsafe) static var offUntil: Date?
    static var areOff: Bool { offUntil.map { $0 > .now } ?? false }

    static func error(status: Int, body: String, now: Date) -> NetError {
        let j = (try? JSONSerialization.jsonObject(with: Data(body.utf8))) as? JSONDict
        let back = now.addingTimeInterval(j?.num("retryAfter") ?? 24 * 3600)
        switch j?.str("error") {
        case "lookup_off": return .lookupsOff
        case "lookup_month_limit": return .lookupsUsedUp(until: back)
        case "lookup_person_limit": return .lookupLimit(until: back)
        default: return .http(status, body)
        }
    }
}
