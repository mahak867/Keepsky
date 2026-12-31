import SceneKit
import simd
import UIKit

// The lights on the small planes of the sky view by night: red on the left wing tip, green on the right, white on the
// tail, a red beacon on the back, and warm cabin windows. By day they are hidden, and nothing here moves.

/// Holds one plane's lights, and what they were last set to.
final class SkyLampNode: SCNNode {
    fileprivate var model = ""
    fileprivate var windows: [SCNMaterial] = []
    fileprivate var windowsReady = false
    fileprivate var windowsLit = false
    fileprivate var strength = -1.0
    fileprivate var width = 0.0
    fileprivate var flashing = false
    /// 0 to 1: how far into its round this plane's blinking starts, so no two planes blink together.
    fileprivate var late = 0.0

    override init() { super.init() }
    required init?(coder: NSCoder) { super.init(coder: coder) }
}

@MainActor enum SkyPlaneLights {
    /// Where the lights sit, in metres of the model.
    struct Spots {
        var left: SIMD3<Float>, right: SIMD3<Float>, tail: SIMD3<Float>, back: SIMD3<Float>
        var length: Float
    }

    static let nodeName = "sky-lights"
    /// The widest points of a helicopter are its blades, so its side lights sit on its body.
    private static let rotors: Set<String> = ["EC35"]
    /// Small cabins with big panes, where a full glow would look like a lantern.
    private static let bigPanes: Set<String> = ["C172", "EC35"]

    private static var spotsByModel: [String: Spots] = [:]
    /// The window pictures, about 2 MB each, let go when memory is short. Being made: one piece of work a model.
    private static let glows = NSCache<NSString, UIImage>()
    private static var making: [String: Task<UIImage?, Never>] = [:]
    private static var discs: [String: SCNPlane] = [:]

    // MARK: What the sky view calls

    /// Adds the lights once to a plane made by `SkyPlaneModel.node`.
    static func fit(_ plane: SCNNode, model: String) {
        guard lamps(on: plane) == nil, let at = spots(of: plane, model: model) else { return }
        let all = SkyLampNode()
        all.name = nodeName
        all.model = model
        all.late = Double.random(in: 0..<1)
        all.windows = ownWindows(of: plane)
        // A little nearer to the eye than the point itself, so the wing it sits on doesn't cut the light in half.
        let nearer = at.length * 0.025
        let red = SIMD3<Double>(1, 0.1, 0.07), green = SIMD3<Double>(0.1, 1, 0.35), white = SIMD3<Double>(1, 1, 1)
        all.addChildNode(light("left", at: at.left, nearer: nearer, colour: red, flash: true))
        all.addChildNode(light("right", at: at.right, nearer: nearer, colour: green, flash: true))
        all.addChildNode(light("tail", at: at.tail, nearer: nearer, colour: white, flash: false))
        all.addChildNode(light("beacon", at: at.back, nearer: nearer, colour: red, flash: false))
        all.isHidden = true
        plane.addChildNode(all)
    }

    /// `strength` 0 by day to 1 in full night. `size` is the width of one light with its glow, in points on the screen, and
    /// `scale` how many points one metre of the model takes now. Cheap when nothing has changed.
    static func set(_ plane: SCNNode, strength: Double, size: Double, scale: Double, still: Bool) {
        guard let all = lamps(on: plane) else { return }
        // In steps of a hundredth, so the sun's slow way down doesn't touch the scene on every call.
        let s = strength.isFinite ? (max(0, min(1, strength)) * 100).rounded() / 100 : 0
        if s != all.strength {
            let wasDark = all.strength > 0
            all.strength = s
            all.isHidden = s <= 0
            all.opacity = CGFloat(s)
            lightWindows(all, strength: s)
            if wasDark != (s > 0) {
                for spot in all.childNodes { spot.constraints = s > 0 ? [SCNBillboardConstraint()] : nil }
            }
        }
        let flashing = s > 0 && !still
        if flashing != all.flashing {
            all.flashing = flashing
            if flashing { startBlinking(all) } else { stopBlinking(all) }
        }
        guard s > 0, size.isFinite, scale.isFinite, size > 0, scale > 0 else { return }
        let width = size / scale
        guard abs(width - all.width) > width * 0.01 else { return }
        all.width = width
        for spot in all.childNodes {
            for disc in spot.childNodes {
                let w = Float(disc.name == "flash" ? width * 1.7 : width)
                disc.scale = SCNVector3(w, w, w)
            }
        }
    }

    // MARK: Lights

    private static func lamps(on plane: SCNNode) -> SkyLampNode? {
        for n in plane.childNodes { if let l = n as? SkyLampNode { return l } }
        return nil
    }

    private static func light(_ name: String, at p: SIMD3<Float>, nearer: Float, colour: SIMD3<Double>, flash: Bool) -> SCNNode {
        let spot = SCNNode()
        spot.name = name
        spot.simdPosition = p
        let glow = SCNNode(geometry: disc(colour))
        glow.name = "glow"
        glow.simdPosition = SIMD3<Float>(0, 0, nearer)
        glow.castsShadow = false
        glow.renderingOrder = 20
        spot.addChildNode(glow)
        if flash {
            let burst = SCNNode(geometry: disc(SIMD3<Double>(1, 1, 1)))
            burst.name = "flash"
            burst.simdPosition = SIMD3<Float>(0, 0, nearer * 1.1)
            burst.castsShadow = false
            burst.renderingOrder = 21
            burst.opacity = 0
            spot.addChildNode(burst)
        }
        return spot
    }

    private static func startBlinking(_ all: SkyLampNode) {
        for name in ["left", "right"] {
            guard let burst = all.childNode(withName: name, recursively: false)?.childNode(withName: "flash", recursively: false) else { continue }
            let up = SCNAction.fadeOpacity(to: 1, duration: 0.03), down = SCNAction.fadeOpacity(to: 0, duration: 0.08)
            burst.runAction(round(of: 1.25, late: all.late, up: up, down: down), forKey: "blink")
        }
        if let glow = all.childNode(withName: "beacon", recursively: false)?.childNode(withName: "glow", recursively: false) {
            glow.opacity = 0.15
            let up = SCNAction.fadeOpacity(to: 1, duration: 0.2), down = SCNAction.fadeOpacity(to: 0.15, duration: 0.35)
            glow.runAction(round(of: 1.8, late: all.late, up: up, down: down), forKey: "blink")
        }
    }

    private static func stopBlinking(_ all: SkyLampNode) {
        for spot in all.childNodes {
            for disc in spot.childNodes {
                disc.removeAllActions()
                disc.opacity = disc.name == "flash" ? 0 : 1
            }
        }
    }

    /// One light up and down again in a round of so many seconds, for ever.
    private static func round(of seconds: Double, late: Double, up: SCNAction, down: SCNAction) -> SCNAction {
        let rest = max(0, seconds - up.duration - down.duration), before = rest * late
        return SCNAction.repeatForever(SCNAction.sequence([SCNAction.wait(duration: before), up, down, SCNAction.wait(duration: rest - before)]))
    }

    /// A round light one metre wide, shared by every plane.
    private static func disc(_ colour: SIMD3<Double>) -> SCNPlane {
        let key = "\(colour.x)|\(colour.y)|\(colour.z)"
        if let ready = discs[key] { return ready }
        let g = SCNPlane(width: 1, height: 1), m = SCNMaterial()
        m.lightingModel = .constant
        m.diffuse.contents = softRound(colour)
        m.diffuse.mipFilter = .linear
        // Plain see-through and not additive: the view is clear and lies on the map, so a light has to bring its own
        // cover. Adding colour where the cover stays 0 could be lost when the two are put together.
        m.blendMode = .alpha
        m.isDoubleSided = true
        m.writesToDepthBuffer = false
        m.readsFromDepthBuffer = true
        g.materials = [m]
        discs[key] = g
        return g
    }

    /// A white middle in a soft glow of the colour, already multiplied by its own cover.
    private static func softRound(_ colour: SIMD3<Double>) -> UIImage {
        let n = 96
        var px = [UInt8](repeating: 0, count: n * n * 4)
        for y in 0..<n {
            for x in 0..<n {
                let dx = (Double(x) + 0.5) / Double(n) * 2 - 1, dy = (Double(y) + 0.5) / Double(n) * 2 - 1
                let d = (dx * dx + dy * dy).squareRoot()
                guard d < 1 else { continue }
                let t = max(0, min(1, (0.24 - d) / 0.16)), core = t * t * (3 - 2 * t)
                let cover = min(1, core + pow(1 - d, 2.6) * 0.75), pale = core * 0.75
                let i = (y * n + x) * 4
                px[i] = UInt8((colour.x * (1 - pale) + pale) * cover * 255)
                px[i + 1] = UInt8((colour.y * (1 - pale) + pale) * cover * 255)
                px[i + 2] = UInt8((colour.z * (1 - pale) + pale) * cover * 255)
                px[i + 3] = UInt8(cover * 255)
            }
        }
        return SkyAirScene.Stage.picture(&px, n, n)
    }

    // MARK: Windows

    /// The cabin windows are painted on the body's picture, so the paint gets its own copy on each plane. The material named
    /// "dark" isn't glass: it is the engine intakes, propeller and rotor blades, and tyres.
    private static func ownWindows(of plane: SCNNode) -> [SCNMaterial] {
        var out: [SCNMaterial] = []
        for n in nodes(under: plane) {
            guard let old = n.geometry, old.materials.contains(where: { ($0.name ?? "").contains("paint") }),
                  let g = old.copy() as? SCNGeometry else { continue }
            var list: [SCNMaterial] = []
            for m in g.materials {
                if (m.name ?? "").contains("paint"), let own = m.copy() as? SCNMaterial {
                    out.append(own)
                    list.append(own)
                } else {
                    list.append(m)
                }
            }
            g.materials = list
            n.geometry = g
        }
        return out
    }

    private static func lightWindows(_ all: SkyLampNode, strength: Double) {
        if strength > 0, !all.windowsReady {
            all.windowsReady = true
            if let picture = glows.object(forKey: all.model as NSString) {
                put(picture, on: all)
            } else {
                // Off the main thread: reading and painting it takes a moment, and every type comes at once at nightfall.
                Task { [weak all] in
                    guard let picture = await prepare(all?.model ?? ""), let all else { return }
                    put(picture, on: all)
                    dim(all)
                }
            }
        }
        dim(all)
    }

    private static func put(_ picture: UIImage, on all: SkyLampNode) {
        for m in all.windows {
            m.emission.contents = picture
            m.emission.contentsTransform = m.diffuse.contentsTransform
            m.emission.mappingChannel = m.diffuse.mappingChannel
            m.emission.wrapS = m.diffuse.wrapS
            m.emission.wrapT = m.diffuse.wrapT
            m.emission.minificationFilter = .linear
            m.emission.magnificationFilter = .linear
            m.emission.mipFilter = .linear
        }
        all.windowsLit = true
    }

    private static func dim(_ all: SkyLampNode) {
        guard all.windowsLit else { return }
        let strength = max(0, all.strength)
        // Windows come on later than the lights outside.
        let most = bigPanes.contains(all.model) ? 0.5 : 1.2
        for m in all.windows { m.emission.intensity = CGFloat(strength * strength * most) }
    }

    /// The picture of a model's lit windows, made once and off the main thread.
    static func prepare(_ model: String) async -> UIImage? {
        if let ready = glows.object(forKey: model as NSString) { return ready }
        let panes = bigPanes.contains(model)
        let work = making[model] ?? Task.detached(priority: .utility) { paint(model, oneRoom: panes) }
        making[model] = work
        let picture = await work.value
        making[model] = nil
        if let picture { glows.setObject(picture, forKey: model as NSString) }
        return picture
    }

    /// Black with a warm light wherever the model's own body picture has dark glass.
    nonisolated private static func paint(_ model: String, oneRoom: Bool) -> UIImage? {
        guard let body = bodyPicture(model)?.cgImage else { return nil }
        let w = 1_024, h = 512, info = CGImageAlphaInfo.premultipliedLast.rawValue
        var px = [UInt8](repeating: 0, count: w * h * 4)
        let drawn: Bool = px.withUnsafeMutableBytes { raw -> Bool in
            guard let c = CGContext(data: raw.baseAddress, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4,
                                    space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: info) else { return false }
            c.draw(body, in: CGRect(x: 0, y: 0, width: w, height: h))
            let b = raw.bindMemory(to: UInt8.self)
            // The first tenth is the pilots' windscreen, which stays nearly dark at night. Small cabins are one room.
            let cockpit = oneRoom ? 0 : w * 95 / 1_000
            for i in 0..<(w * h) {
                let o = i * 4, brightest = Int(max(b[o], max(b[o + 1], b[o + 2])))
                // Glass is under 47 in every model, and the darkest paint is 128.
                var k = max(0, min(45, 95 - brightest))
                if i % w < cockpit { k = k * 3 / 10 }
                b[o] = UInt8(255 * k / 45)
                b[o + 1] = UInt8(205 * k / 45)
                b[o + 2] = UInt8(140 * k / 45)
                b[o + 3] = 255
            }
            return true
        }
        guard drawn else { return nil }
        return SkyAirScene.Stage.picture(&px, w, h)
    }

    /// The body's picture out of the model's own file. A usdz is a zip whose files are never squeezed, so it lies there whole.
    nonisolated static func bodyPicture(_ model: String) -> UIImage? {
        guard let url = Bundle.main.url(forResource: model, withExtension: "usdz"), let data = try? Data(contentsOf: url) else { return nil }
        let b = [UInt8](data)
        func number(_ at: Int, _ count: Int) -> Int {
            var n = 0
            for k in 0..<count { n |= Int(b[at + k]) << (8 * k) }
            return n
        }
        var at = 0
        while at + 30 <= b.count, number(at, 4) == 0x0403_4b50 {
            let size = number(at + 18, 4), nameEnd = at + 30 + number(at + 26, 2), start = nameEnd + number(at + 28, 2), end = start + size
            guard end <= b.count else { return nil }
            let name = String(decoding: b[(at + 30)..<nameEnd], as: UTF8.self)
            if name.hasSuffix("-body.png") { return number(at + 8, 2) == 0 ? UIImage(data: Data(b[start..<end])) : nil }
            at = end
        }
        return nil
    }

    // MARK: Places

    /// Found on the model's own points, once for each model: the furthest out to each side, the tail's end, and the top of
    /// the back near the middle. The nose is along -x and up is y, so the left is +z.
    static func spots(of plane: SCNNode, model: String) -> Spots? {
        if let ready = spotsByModel[model] { return ready }
        let all = points(of: plane)
        guard let first = all.first else { return nil }
        var lo = first, hi = first
        for p in all { lo = simd_min(lo, p); hi = simd_max(hi, p) }
        let size = hi - lo, middle = (lo.x + hi.x) / 2, rotor = rotors.contains(model)
        let near = all.filter { abs($0.x - middle) < size.x * 0.08 }
        // On a helicopter: between the skids and the engine for the sides, and under the blades for the beacon.
        let sides = rotor ? near.filter { $0.y > lo.y + size.y * 0.3 && $0.y < lo.y + size.y * 0.6 } : all
        let backs = rotor ? near.filter { $0.y < lo.y + size.y * 0.8 } : near.filter { abs($0.z) < 1.5 }
        guard let left = furthest(sides, SIMD3<Float>(0, 0, 1)), let right = furthest(sides, SIMD3<Float>(0, 0, -1)),
              let tail = furthest(all, SIMD3<Float>(1, 0, 0)), let back = furthest(backs, SIMD3<Float>(0, 1, 0)) else { return nil }
        let found = Spots(left: left, right: right, tail: tail, back: back, length: size.x)
        spotsByModel[model] = found
        return found
    }

    /// The middle of the points that lie furthest one way, within two centimetres.
    private static func furthest(_ list: [SIMD3<Float>], _ way: SIMD3<Float>) -> SIMD3<Float>? {
        guard let most = list.map({ simd_dot($0, way) }).max() else { return nil }
        var sum = SIMD3<Float>(0, 0, 0), count: Float = 0
        for p in list where simd_dot(p, way) > most - 0.02 { sum += p; count += 1 }
        return count > 0 ? sum / count : nil
    }

    /// Every node under this one, not itself.
    private static func nodes(under top: SCNNode) -> [SCNNode] {
        var out: [SCNNode] = [], next = top.childNodes
        while let n = next.popLast() {
            out.append(n)
            next.append(contentsOf: n.childNodes)
        }
        return out
    }

    /// The model's points in the plane's own space. The files hold them with z up, and a node above turns them, so each
    /// node's place counts.
    private static func points(of plane: SCNNode) -> [SIMD3<Float>] {
        var out: [SIMD3<Float>] = []
        for n in nodes(under: plane) {
            guard let source = n.geometry?.sources(for: .vertex).first else { continue }
            var m = n.simdTransform, above = n.parent
            while let a = above, a !== plane { m = simd_mul(a.simdTransform, m); above = a.parent }
            let bytes = source.bytesPerComponent, stride = source.dataStride, offset = source.dataOffset, data = source.data
            guard source.usesFloatComponents, source.componentsPerVector >= 3, bytes == 4 || bytes == 8, stride > 0 else { continue }
            data.withUnsafeBytes { (raw: UnsafeRawBufferPointer) in
                func value(_ at: Int) -> Float {
                    bytes == 4 ? raw.loadUnaligned(fromByteOffset: at, as: Float.self) : Float(raw.loadUnaligned(fromByteOffset: at, as: Double.self))
                }
                for i in 0..<source.vectorCount {
                    let at = offset + i * stride
                    guard at + bytes * 3 <= raw.count else { break }
                    let p = simd_mul(m, SIMD4<Float>(value(at), value(at + bytes), value(at + bytes * 2), 1))
                    if p.x.isFinite, p.y.isFinite, p.z.isFinite { out.append(SIMD3<Float>(p.x, p.y, p.z)) }
                }
            }
        }
        return out
    }
}
