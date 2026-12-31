import SceneKit
import XCTest
@testable import Keepsky

@MainActor
final class SkyPlaneLightsTests: XCTestCase {
    private let models = ["A321", "C172", "EC35"]

    private func plane(_ model: String) throws -> SCNNode {
        let made = try XCTUnwrap(SkyPlaneModel.node(model, accent: .blue), "\(model) is in the app")
        SkyPlaneLights.fit(made.node, model: model)
        return made.node
    }

    private func lamps(_ plane: SCNNode) throws -> SCNNode {
        try XCTUnwrap(plane.childNode(withName: SkyPlaneLights.nodeName, recursively: false))
    }

    private func place(_ name: String, _ plane: SCNNode) throws -> SIMD3<Float> {
        let all = try lamps(plane)
        return try XCTUnwrap(all.childNode(withName: name, recursively: false)).simdPosition
    }

    private func running(_ top: SCNNode) -> Int {
        (top.hasActions ? 1 : 0) + top.childNodes.reduce(0) { $0 + running($1) }
    }

    func testLightsSitWhereARealPlaneHasThem() throws {
        // How far out the side lights are: half of the real span, and the helicopter's body.
        let out: [String: Float] = ["A321": 17.9, "C172": 5.5, "EC35": 0.77]
        for model in models {
            let p = try plane(model)
            let left = try place("left", p), right = try place("right", p), tail = try place("tail", p), beacon = try place("beacon", p)
            // The nose is along -x and up is y, so the left is +z.
            XCTAssertEqual(left.z, out[model] ?? 0, accuracy: 0.15, model)
            XCTAssertEqual(right.z, -(out[model] ?? 0), accuracy: 0.15, model)
            XCTAssertEqual(left.y, right.y, accuracy: 0.1, model)
            XCTAssertEqual(left.x, right.x, accuracy: 0.1, model)
            XCTAssertGreaterThan(tail.x, left.x + 2, model)
            XCTAssertEqual(tail.z, 0, accuracy: 0.2, model)
            XCTAssertEqual(beacon.z, 0, accuracy: 0.2, model)
            XCTAssertLessThan(beacon.x, tail.x, model)
        }
    }

    func testFittingTwiceAddsNothing() throws {
        for model in models {
            let p = try plane(model), before = p.childNodes.count
            SkyPlaneLights.fit(p, model: model)
            XCTAssertEqual(p.childNodes.count, before, model)
            XCTAssertEqual(try lamps(p).childNodes.count, 4, model)
        }
    }

    func testDayHidesThemAndStopsEverything() throws {
        for model in models {
            let p = try plane(model), l = try lamps(p)
            XCTAssertTrue(l.isHidden, model)
            SkyPlaneLights.set(p, strength: 1, size: 16, scale: 1.5, still: false)
            XCTAssertFalse(l.isHidden, model)
            XCTAssertEqual(running(p), 3, "two wing tips and the beacon, \(model)")
            SkyPlaneLights.set(p, strength: 0, size: 16, scale: 1.5, still: false)
            XCTAssertTrue(l.isHidden, model)
            XCTAssertEqual(running(p), 0, model)
            XCTAssertTrue(l.childNodes.allSatisfy { ($0.constraints ?? []).isEmpty }, model)
        }
    }

    func testReduceMotionGivesSteadyLights() throws {
        let p = try plane("A321"), l = try lamps(p)
        SkyPlaneLights.set(p, strength: 1, size: 16, scale: 1.5, still: false)
        SkyPlaneLights.set(p, strength: 1, size: 16, scale: 1.5, still: true)
        XCTAssertFalse(l.isHidden)
        XCTAssertEqual(running(p), 0)
        XCTAssertEqual(l.childNode(withName: "beacon", recursively: false)?.childNodes.first?.opacity, 1)
        XCTAssertEqual(l.childNode(withName: "left", recursively: false)?.childNode(withName: "flash", recursively: false)?.opacity, 0)
    }

    func testALightKeepsItsWidthOnTheScreen() throws {
        let p = try plane("A321"), l = try lamps(p)
        let glow = try XCTUnwrap(l.childNode(withName: "tail", recursively: false)?.childNodes.first)
        SkyPlaneLights.set(p, strength: 1, size: 16, scale: 2, still: true)
        XCTAssertEqual(glow.scale.x, 8, accuracy: 0.01)
        SkyPlaneLights.set(p, strength: 1, size: 16, scale: 4, still: true)
        XCTAssertEqual(glow.scale.x, 4, accuracy: 0.01)
    }

    func testWindowsGlowByNightOnThisPlaneOnly() async throws {
        func paint(_ top: SCNNode) -> SCNMaterial? {
            var found: SCNMaterial?
            top.enumerateHierarchy { n, _ in
                if found == nil { found = n.geometry?.materials.first { ($0.name ?? "").contains("paint") } }
            }
            return found
        }
        for model in models {
            XCTAssertNotNil(SkyPlaneLights.bodyPicture(model), model)
            let a = try plane(model), b = try plane(model), made = await SkyPlaneLights.prepare(model)
            XCTAssertNotNil(made, model)
            SkyPlaneLights.set(a, strength: 1, size: 16, scale: 1.5, still: true)
            let lit = try XCTUnwrap(paint(a), model), other = try XCTUnwrap(paint(b), model)
            XCTAssertTrue(lit.emission.contents is UIImage, model)
            XCTAssertGreaterThan(lit.emission.intensity, 0.4, model)
            XCTAssertFalse(lit === other, model)
            XCTAssertFalse(other.emission.contents is UIImage, model)
            SkyPlaneLights.set(a, strength: 0, size: 16, scale: 1.5, still: true)
            XCTAssertEqual(lit.emission.intensity, 0, model)
        }
    }
}
