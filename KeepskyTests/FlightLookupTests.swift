import XCTest
@testable import Keepsky

/// Flight lookups through the Keepsky server (backend/src/lookup.ts). Made-up answers: nothing here goes online.
final class FlightLookupTests: XCTestCase {
    private func data(_ s: String) -> Data { Data(s.utf8) }

    func testAnAnswerKeepsTheTimeItWasFetched() throws {
        let fetched = 1_801_634_400.0
        let answer = try AeroDataBoxProvider.read(data("""
        {"source":"AeroDataBox","fetchedAt":\(Int(fetched)),"freshUntil":\(Int(fetched) + 900),"data":[{"number":"XX 12","status":"Expected",
          "departure":{"airport":{"iata":"LHR"},"scheduledTime":{"utc":"2027-02-03 10:05Z"},"gate":"A1"},
          "arrival":{"airport":{"iata":"JFK"},"scheduledTime":{"utc":"2027-02-03 18:10Z"}}}]}
        """))
        let leg = try XCTUnwrap((answer.data as? [JSONDict])?.first)
        let f = try XCTUnwrap(AeroDataBoxProvider.parseFlight(leg, at: answer.fetchedAt))
        XCTAssertEqual(f.departure.gate, "A1")
        // The app says how old a fact is. An answer shared by the server is as old as the day it was fetched, not new.
        XCTAssertEqual(f.lastUpdated, Date(timeIntervalSince1970: fetched))
        XCTAssertEqual(f.stamp(.depGate)?.observedAt, Date(timeIntervalSince1970: fetched))
        XCTAssertThrowsError(try AeroDataBoxProvider.read(data("<html>")))
    }

    func testEveryRefusalSaysWhatToDo() {
        let now = Date(timeIntervalSince1970: 1_801_634_400)
        func message(_ status: Int, _ body: String) -> String { FriendlyError.message(for: LookupRefusal.error(status: status, body: body, now: now)) }
        let month = message(403, #"{"error":"lookup_month_limit","retryAfter":864000}"#)
        let mine = message(403, #"{"error":"lookup_person_limit","retryAfter":3600}"#)
        let off = message(501, #"{"error":"lookup_off"}"#)
        let busy = message(503, #"{"error":"lookup_busy"}"#)
        XCTAssertEqual(Set([month, mine, off, busy]).count, 4)
        XCTAssertTrue(month.contains(now.addingTimeInterval(864_000).formatted(.dateTime.day().month(.wide))), month)
        for m in [month, mine, off, busy] { XCTAssertFalse(m.contains("lookup_") || m.contains("403"), m) }
    }

    func testReopeningAFlightAsksNothingUntilTheAnswerIsOld() async {
        let memory = LookupMemory(), url = URL(string: "https://keepsky.invalid/v1/lookup/flights/XX12/2027-02-03")!
        let t = Date(timeIntervalSince1970: 1_801_634_400), body = data(#"{"fetchedAt":1801634400,"freshUntil":1801635300,"data":[]}"#)
        await memory.keep(body, for: url, now: t)
        let soon = await memory.answer(url, now: t.addingTimeInterval(890)), later = await memory.answer(url, now: t.addingTimeInterval(900))
        XCTAssertEqual(soon, body)
        XCTAssertNil(later)
    }
}
