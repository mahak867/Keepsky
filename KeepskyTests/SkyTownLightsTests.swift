import XCTest
@testable import Keepsky

final class SkyTownLightsTests: XCTestCase {
    private let chennai = Coord(lat: 13.08, lon: 80.27)

    func testChennaiIsBrightAndMostOfItsLampsAreNearTheCity() throws {
        let lights = try XCTUnwrap(SkyTownLights.around(chennai), "night-lights.pack is missing or can't be read")
        XCTAssertGreaterThan(lights.points.count, 15_000)
        XCTAssertLessThanOrEqual(lights.points.count, SkyTownLights.most)
        let near = lights.points.filter { ($0.east * $0.east + $0.north * $0.north).squareRoot() < 30 }.count
        XCTAssertGreaterThan(near, lights.points.count / 2)
        // The sea begins at the east side of the city.
        XCTAssertLessThan(lights.points.filter { $0.east > 25 }.count, lights.points.count / 50)
        for p in lights.points {
            XCTAssertTrue((0...1).contains(p.strength) && (0...1).contains(p.warmth))
            XCTAssertLessThan((p.east * p.east + p.north * p.north).squareRoot(), 140)
        }
    }

    func testGlowIsBrightestInTownAndGoneAtItsEdge() throws {
        let lights = try XCTUnwrap(SkyTownLights.around(chennai)), side = lights.side
        XCTAssertEqual(side, 256)
        XCTAssertEqual(lights.glow.count, side * side)
        // 10 km west of the middle is town, 60 km east is sea.
        XCTAssertGreaterThan(lights.glow[128 * side + 118], 100)
        XCTAssertLessThan(lights.glow[128 * side + 187], 5)
        for i in 0..<side {
            XCTAssertEqual(lights.glow[i], 0)
            XCTAssertEqual(lights.glow[(side - 1) * side + i], 0)
            XCTAssertEqual(lights.glow[i * side], 0)
            XCTAssertEqual(lights.glow[i * side + side - 1], 0)
        }
    }

    func testSamePlaceGivesTheSameLamps() throws {
        let a = try XCTUnwrap(SkyTownLights.around(chennai)), b = try XCTUnwrap(SkyTownLights.around(chennai))
        XCTAssertEqual(a.points, b.points)
        XCTAssertEqual(a.glow, b.glow)
    }

    func testOpenOceanIsDark() {
        XCTAssertTrue(SkyTownLights.around(Coord(lat: 0, lon: -150))?.points.isEmpty ?? true)
    }

    func testDateLineAndPolesDoNotCrash() {
        XCTAssertFalse(SkyTownLights.around(Coord(lat: -17.7, lon: 178))?.points.isEmpty ?? true)
        for c in [Coord(lat: -16.8, lon: 179.99), Coord(lat: -16.8, lon: -180), Coord(lat: 89, lon: 10), Coord(lat: 90, lon: 0), Coord(lat: -90, lon: 0)] {
            _ = SkyTownLights.around(c)
        }
    }

    func testLightRunsOnOverTheEdgesOfThePictures() throws {
        var pack = try XCTUnwrap(NightLightPack())
        XCTAssertGreaterThan(pack.light(lat: 13.08, lon: 80.2), 0.9)
        XCTAssertLessThan(pack.light(lat: 13.08, lon: 81.5), 0.05)
        let step = 0.0000001
        // London is 0.1 degree from the edge at longitude 0; the next ones pass over Europe.
        for lat in stride(from: 36.0, through: 60.0, by: 1.5) {
            for lon in [-180.0, 0, 11.25, 22.5] {
                XCTAssertEqual(pack.light(lat: lat, lon: lon - step), pack.light(lat: lat, lon: lon + step), accuracy: 0.06)
            }
        }
        for lon in stride(from: -10.0, through: 40, by: 2.5) {
            XCTAssertEqual(pack.light(lat: 45 - step, lon: lon), pack.light(lat: 45 + step, lon: lon), accuracy: 0.06)
        }
    }

    func testGroundAndPlaceAreEachOthersOpposite() {
        for c in [chennai, Coord(lat: 89, lon: 10), Coord(lat: -17.7, lon: 179.9)] {
            let p = SkyTownLights.place(c, SkyTownLights.ground(c, east: 80, north: -45))
            XCTAssertEqual(p.east, 80, accuracy: 0.01)
            XCTAssertEqual(p.north, -45, accuracy: 0.01)
        }
    }
}
