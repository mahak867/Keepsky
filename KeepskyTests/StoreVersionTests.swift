import XCTest
@testable import Keepsky

/// What the App Store version does without a flight-data key and without permission for live planes.
final class StoreVersionTests: XCTestCase {
    private let day = DateComponents(year: 2027, month: 2, day: 3)

    func testWithoutAKeyNothingIsMadeUpForARealFlight() async throws {
        let p = EnteredTimesProvider()
        XCTAssertFalse(p.isDemo)
        XCTAssertFalse(p.looksThingsUp)
        let lhr = try XCTUnwrap(AirportDatabase.shared.airport("LHR")), jfk = try XCTUnwrap(AirportDatabase.shared.airport("JFK"))
        let mine = Flight(number: "BA 117", airlineName: "", airlineIATA: "BA", departure: FlightEndpoint(airport: lhr, scheduled: .now),
                          arrival: FlightEndpoint(airport: jfk, scheduled: .now.addingTimeInterval(8 * 3600)))
        do { _ = try await p.flights(number: "BA 117", day: day); XCTFail("looked up") } catch {}
        do { _ = try await p.refresh(mine); XCTFail("refreshed") } catch {}
        do { _ = try await p.board(lhr, from: .now, hours: 6); XCTFail("a board") } catch {}
        let inbound = try await p.inbound(for: mine), delays = try await p.airportDelays(lhr)
        XCTAssertNil(inbound)
        XCTAssertNil(delays)
        let past = await p.history(of: mine, days: 3)
        XCTAssertTrue(past.isEmpty)
    }

    func testTheStoreVersionHasNoLivePlanes() {
        XCTAssertEqual(LivePlanes.allowed, !Edition.isStore)
        var s = AppSettings()
        s.useADSBFi = true
        s.useOpenSky = true
        XCTAssertFalse(s.liveNetworks(livePlanes: false).contains { _ in true }, "A network would be asked")
        XCTAssertFalse(s.liveNetworks(livePlanes: true).isEmpty)
        XCTAssertFalse(AircraftPhotos.permitted)
        XCTAssertEqual(ShellTab.dock(livePlanes: false), [.feed, .flights, .airports, .passport])
        XCTAssertEqual(ShellTab.dock(livePlanes: true), [.feed, .flights, .sky, .passport])
    }

    func testChoosingTheAirportKeepsTheTimeOnTheTicket() throws {
        let india = try XCTUnwrap(TimeZone(identifier: "Asia/Kolkata")), london = try XCTUnwrap(TimeZone(identifier: "Europe/London"))
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = india
        let nine = try XCTUnwrap(cal.date(from: DateComponents(year: 2027, month: 2, day: 3, hour: 9, minute: 5)))
        let moved = ManualEntry.sameClock(nine, from: india, to: london)
        cal.timeZone = london
        XCTAssertEqual(cal.dateComponents([.year, .month, .day, .hour, .minute], from: moved), DateComponents(year: 2027, month: 2, day: 3, hour: 9, minute: 5))
    }

    func testTheAirlineFollowsFromTheNumber() {
        XCTAssertEqual(ManualEntry.airlineName("BA 117"), "British Airways")
        XCTAssertEqual(ManualEntry.airlineName("XX 12"), "")
        XCTAssertEqual(ManualEntry.airlineName(""), "")
    }

    func testAPrivateOwnersNameIsNeverShown() {
        let person = SkyAircraftIdentity(manufacturer: "Cessna", model: "172S", icaoType: "C172", registration: "N123AB", owner: "Smith John A", operatorCode: nil)
        XCTAssertNil(person.operatorName)
        XCTAssertEqual(person.summary, person.modelLine)
        let company = SkyAircraftIdentity(manufacturer: "Cessna", model: "172S", icaoType: "C172", registration: "N123AB", owner: "Coast Flight Aviation Inc", operatorCode: nil)
        XCTAssertEqual(company.operatorName, "Coast Flight Aviation Inc")
    }

    func testOnlyPublicHolidaysCount() {
        let days: [JSONDict] = [["date": "2027-01-01", "name": "New Year's Day", "holidayTypes": ["Public"]],
                                ["date": "2027-02-08", "name": "Winter break", "holidayTypes": ["School"]], ["name": "No date"]]
        XCTAssertEqual(Holidays.parse(days), ["2027-01-01": "New Year's Day"])
    }
}
