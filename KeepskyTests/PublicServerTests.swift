import XCTest
@testable import Keepsky

/// The server a new install starts with, and what stays off until someone turns it on.
@MainActor
final class PublicServerTests: XCTestCase {
    func testThePublicServerIsAUsableAddress() throws {
        let url = try XCTUnwrap(BackendClient.normalizedBaseURL(AppLinks.publicServer))
        XCTAssertEqual(url.absoluteString, AppLinks.publicServer, "stored and compared exactly as written")
        XCTAssertEqual(url.scheme, "https")
        XCTAssertTrue(url.path.isEmpty)
        XCTAssertEqual(BackendClient(baseURL: url, identity: nil).infoRequest().url?.absoluteString, AppLinks.publicServer + "/v1/info")
    }

    func testANewInstallGetsThePublicServer() {
        XCTAssertEqual(ServerChoice.address(stored: nil, isolated: false), AppLinks.publicServer)
    }

    func testAStoredAddressIsKept() {
        XCTAssertEqual(ServerChoice.address(stored: "https://keepsky.example.workers.dev", isolated: false), "https://keepsky.example.workers.dev")
        XCTAssertEqual(ServerChoice.address(stored: "", isolated: false), "", "Disconnect means no server, also after an update")
    }

    func testScreenshotsAndTestsStayAwayFromThePublicServer() {
        XCTAssertEqual(ServerChoice.address(stored: nil, isolated: true), "")
        XCTAssertEqual(ServerChoice.address(stored: "https://keepsky.invalid", isolated: true), "https://keepsky.invalid")
        // This process hosts the unit tests: no server, no sync.
        XCTAssertNil(BackendSync.shared.baseURL)
        XCTAssertFalse(BackendSync.shared.isConfigured)
        XCTAssertFalse(LiveShareManager.shared.isAvailable)
    }

    func testNoPublicServerMeansNoServer() {
        XCTAssertEqual(ServerChoice.address(stored: nil, isolated: false, publicServer: ""), "")
        XCTAssertFalse(ServerChoice.isPublic("", publicServer: ""))
        XCTAssertFalse(ServerChoice.isPublic("https://keepsky.example.workers.dev", publicServer: ""))
    }

    func testSyncStartsOffOnANewInstall() {
        XCTAssertFalse(ServerChoice.syncIsOn(stored: nil, storedAddress: nil), "a key left in the Keychain doesn't turn sync on")
        XCTAssertFalse(ServerChoice.syncIsOn(stored: nil, storedAddress: ""))
    }

    func testSyncStaysOnForPeopleWithTheirOwnServer() {
        XCTAssertTrue(ServerChoice.syncIsOn(stored: nil, storedAddress: "https://keepsky.example.workers.dev"))
        XCTAssertFalse(ServerChoice.syncIsOn(stored: false, storedAddress: "https://keepsky.example.workers.dev"))
        XCTAssertTrue(ServerChoice.syncIsOn(stored: true, storedAddress: nil), "turned on with the public server")
    }

    func testThePublicServerIsRecognisedHoweverItIsTyped() {
        for typed in [AppLinks.publicServer, AppLinks.publicServer + "/", " " + AppLinks.publicServer + " ",
                      String(AppLinks.publicServer.dropFirst("https://".count))] {
            XCTAssertTrue(ServerChoice.isPublic(typed), typed)
        }
        for other in ["", "https://keepsky.example.workers.dev", AppLinks.publicServer + "/api", "https://mahakf.xyz"] {
            XCTAssertFalse(ServerChoice.isPublic(other), other)
        }
    }

    /// The website turns away requests that carry a browser's cookie or another site's Origin; the app sends neither.
    func testRequestsCarryTheDeviceKeyAndNothingOfABrowser() throws {
        let url = try XCTUnwrap(URL(string: AppLinks.publicServer))
        let r = BackendClient(baseURL: url, identity: SyncIdentity.generate()).getSyncRequest()
        XCTAssertTrue(r.value(forHTTPHeaderField: "Authorization")?.hasPrefix("Bearer ") == true)
        XCTAssertNil(r.value(forHTTPHeaderField: "Origin"))
        XCTAssertNil(r.value(forHTTPHeaderField: "Cookie"))
    }

    func testThePolicyNamesTheServerAndSaysSyncIsOff() throws {
        let part = try XCTUnwrap(PrivacyPolicy.parts.first { $0.id == "server" })
        let all = part.paragraphs.joined(separator: " ")
        XCTAssertEqual(PrivacyPolicy.serverHost, URL(string: AppLinks.publicServer)?.host)
        XCTAssertTrue(all.contains(PrivacyPolicy.serverHost), all)
        XCTAssertTrue(all.contains("until you turn sync on"), all)
        XCTAssertFalse(all.contains("until you enter its address"), all)
    }

    func testTheNewWordsAreTranslated() throws {
        let keys = ["Server", "Keepsky's own server", "Use Keepsky's own server", "Sync with the key saved on this device",
                    "The flight feed needs a Keepsky server. Choose one in Settings › Sync and email import.",
                    "Choose a Keepsky server in Settings › Sync and email import first.",
                    "Your flights are not synced, and server flight checks and email import stay off, until you turn sync on in Settings. There you can also use your own server instead, or none.",
                    "Flight lookups, the flight feed, friends, live pages, sync, server flight checks and email import need a Keepsky server. The app comes set to the developer's server, %@. It contacts that server only when you look up or follow a flight or use the feed, friends, comparing, a live page or sync, and then to send a post that was waiting and to keep shared totals, live pages and synced flights up to date."]
        for lang in ["es", "fr", "de", "ja", "hi", "zh-Hans"] {
            let path = try XCTUnwrap(Bundle.main.path(forResource: lang, ofType: "lproj"), "\(lang).lproj missing")
            let b = try XCTUnwrap(Bundle(path: path))
            for key in keys {
                let text = b.localizedString(forKey: key, value: "missing", table: nil)
                XCTAssertNotEqual(text, "missing", "\(lang): \(key)")
                // "Server" is the same word in German.
                if key != "Server" { XCTAssertNotEqual(text, key, "\(lang): \(key)") }
            }
        }
    }
}

/// The invented airlines in the sample flights must not carry a real airline's code.
final class SampleAirlineCodeTests: XCTestCase {
    private let codes = ["XX", "YY", "ZZ", "X0"]

    func testSampleFlightsUseOnlyTheMadeUpCodes() {
        let sample = DemoProvider.sampleFlights(now: .now)
        XCTAssertEqual(Set(sample.map(\.airlineIATA)), Set(codes))
        for f in sample { XCTAssertEqual(FlightNumber.parse(f.number)?.airline, f.airlineIATA, f.number) }
        XCTAssertEqual(Set(WidgetSample.today(now: .now).map(\.airlineIATA)), ["YY"])
    }

    func testNoAirlineInTheDirectoryHasThem() {
        for code in codes { XCTAssertNil(AirlineDirectory.airline(iata: code), code) }
    }

    func testTheyReadAsFlightNumbers() throws {
        for code in codes {
            for typed in ["\(code) 431", "\(code)431", "\(code.lowercased()) 0431", "\(code)-431"] {
                let p = try XCTUnwrap(FlightNumber.parse(typed), typed)
                XCTAssertEqual(p.airline, code, typed)
                XCTAssertEqual(p.number, "431", typed)
            }
        }
    }

    /// The codes changed, the trips didn't: gates and planes are still the ones the airport guide and the
    /// screenshots are drawn around.
    func testTheSampleTripKeepsItsGateAndPlane() throws {
        let f = try XCTUnwrap(DemoProvider.sampleFlights(now: .now).first { $0.number == "YY 431" })
        XCTAssertEqual(f.departure.gate, "D14")
        XCTAssertEqual(f.departure.terminal, "1")
    }
}
