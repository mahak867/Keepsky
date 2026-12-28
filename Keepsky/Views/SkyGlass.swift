import SwiftUI
import MapKit
import SceneKit

// One plane on the whole screen: its 3D model close by over the real land, its name in large letters, and glass panels
// that say where to look and what it is doing. The list's small pictures come from the same models, each turned the way
// you would see it from where you stand.

// MARK: - Glass

struct SkyGlass: ViewModifier {
    var radius: CGFloat = 28
    var deep = false
    @Environment(\.accessibilityReduceTransparency) private var solid

    func body(content: Content) -> some View {
        let shape = RoundedRectangle(cornerRadius: radius, style: .continuous)
        content
            .background {
                if solid {
                    shape.fill(Color(red: 0.11, green: 0.15, blue: 0.25))
                } else {
                    ZStack {
                        shape.fill(.ultraThinMaterial)
                        shape.fill(Color(red: 0.08, green: 0.13, blue: 0.23).opacity(deep ? 0.66 : 0.5))
                        shape.fill(LinearGradient(colors: [.white.opacity(deep ? 0.08 : 0.17), .white.opacity(0.04)], startPoint: .topLeading, endPoint: .bottomTrailing))
                    }
                }
            }
            .overlay { shape.strokeBorder(LinearGradient(colors: [.white.opacity(0.46), .white.opacity(0.12)], startPoint: .top, endPoint: .center), lineWidth: 1) }
            .environment(\.colorScheme, .dark)
    }
}

extension View {
    func skyGlass(radius: CGFloat = 28, deep: Bool = false) -> some View { modifier(SkyGlass(radius: radius, deep: deep)) }
}

extension Color {
    /// The warm mark for the plane itself, on glass.
    static let skySpot = Color(red: 1, green: 0.85, blue: 0.69)
}

/// The light of the hour behind the panels: the sky over you, darkening to the ground.
struct SkyAmbient: View {
    var observer: Coord?
    var now: Date
    static let bar = Color(red: 0.09, green: 0.14, blue: 0.24)

    var body: some View {
        let up = observer.map { SkyChart.sun(observer: $0, date: now).elevationDeg } ?? 20
        let day = max(0, min(1, (up + 6) / 20)), warm = max(0, 1 - abs(up - 2) / 12)
        LinearGradient(stops: [
            .init(color: Self.bar, location: 0),
            .init(color: Color(red: 0.12 + 0.2 * day + 0.16 * warm, green: 0.18 + 0.23 * day, blue: 0.31 + 0.24 * day - 0.08 * warm), location: 0.42),
            .init(color: Color(red: 0.1 + 0.05 * day, green: 0.13 + 0.06 * day, blue: 0.22 + 0.06 * day), location: 1),
        ], startPoint: .top, endPoint: .bottom)
    }
}

// MARK: - Words

enum SkyWords {
    static func height(_ up: Double) -> String {
        switch up {
        case ..<0: return String(localized: "Below the horizon")
        case ..<10: return String(localized: "Just above the horizon")
        case ..<30: return String(localized: "Low in the sky")
        case ..<60: return String(localized: "Part way up")
        case ..<75: return String(localized: "High up")
        default: return String(localized: "Nearly overhead")
        }
    }

    /// A fist held out at arm's length covers about 10 degrees of sky.
    static func fists(_ up: Double) -> Int { let n = Int((up / 10).rounded()); return (1...6).contains(n) ? n : 0 }

    static func where_(_ up: Double) -> String {
        let n = fists(up)
        guard n > 0 else { return height(up) }
        return height(up) + ", " + (n == 1 ? String(localized: "about 1 fist above the horizon") : String(localized: "about \(n) fists above the horizon"))
    }

    /// "Climbing through 11,500 ft at 574 km/h, flying west."
    static func doing(_ p: SkyPlane, miles: Bool) -> Text {
        func big(_ s: String) -> Text { Text(verbatim: s).font(.system(size: 18, weight: .bold)).foregroundColor(.white) }
        let trend = SkyTrend.of(p.verticalRateFpm)
        var t: Text
        if p.altitudeFt == nil {
            t = Text("Height not reported")
        } else {
            let h = big(SkyText.altitude(p.altitudeFt))
            switch trend {
            case .level?: t = big(String(localized: "Level")) + Text(" at ") + h
            case .climbing?: t = big(String(localized: "Climbing")) + Text(" through ") + h
            case .descending?: t = big(String(localized: "Descending")) + Text(" through ") + h
            case nil: t = p.verticalRateFpm == nil ? Text("At ") + h : big(String(localized: "Level")) + Text(" at ") + h
            }
        }
        if let kt = p.groundSpeedKt { t = t + Text(trend == nil ? ", " : " at ") + big(SkyDetailText.speed(knots: kt, miles: miles).replacingOccurrences(of: " ", with: "\u{00A0}").replacingOccurrences(of: "/", with: "\u{2060}/\u{2060}")) }
        if let track = p.trackDeg { t = t + Text(", flying ") + big(SkyText.compass(track)) }
        return t + Text(verbatim: ".")
    }
}

// MARK: - Where to look

/// The horizon ahead of you with the plane over it, and as many fists as it is up.
struct SkyLookStrip: View {
    var bearing: Double
    var up: Double
    var track: Double?

    var body: some View {
        Canvas { g, size in
            let ground = size.height - 24, top = max(38, min(90, up + 14)), mid = size.width / 2
            func y(_ e: Double) -> Double { ground - (ground - 8) * max(0, e) / top }
            func x(_ b: Double) -> Double { mid + b * size.width / 106 }
            for e in [15.0, 30, 60] where e < top {
                var p = Path(); p.move(to: CGPoint(x: 12, y: y(e))); p.addLine(to: CGPoint(x: size.width - 12, y: y(e)))
                g.stroke(p, with: .color(.white.opacity(0.6)), style: StrokeStyle(lineWidth: 1.2, lineCap: .round, dash: [0.5, 7]))
            }
            var line = Path(); line.move(to: CGPoint(x: 4, y: ground)); line.addLine(to: CGPoint(x: size.width - 4, y: ground))
            g.stroke(line, with: .color(.white), style: StrokeStyle(lineWidth: 1.8, lineCap: .round))
            let ways = ["N", "NE", "E", "SE", "S", "SW", "W", "NW"], nearest = Int((bearing / 45).rounded())
            for i in -10...10 {
                let b = ((bearing / 5).rounded() + Double(i)) * 5, main = Int(b) % 45 == 0
                guard abs(b - bearing) < 50 else { continue }
                var p = Path(); p.move(to: CGPoint(x: x(b - bearing), y: ground)); p.addLine(to: CGPoint(x: x(b - bearing), y: ground + (main ? 8 : 4)))
                g.stroke(p, with: .color(.white.opacity(main ? 1 : 0.45)), style: StrokeStyle(lineWidth: 1.4, lineCap: .round))
                if main {
                    let n = Int(b) / 45
                    g.draw(Text(verbatim: ways[((n % 8) + 8) % 8]).font(.system(size: 13, weight: .bold)).foregroundColor(n == nearest ? .skySpot : .white.opacity(0.8)), at: CGPoint(x: x(b - bearing), y: size.height - 6))
                }
            }
            let n = SkyWords.fists(up)
            for i in 0..<n {
                let step = up / Double(n), h = max(4, y(0) - y(step) - 2)
                Self.fist(&g, CGRect(x: mid - h * 0.65, y: y(Double(i + 1) * step) + 1, width: h * 1.3, height: h))
            }
            var plane = g.resolve(Text(Image(systemName: "airplane")).font(.system(size: 19, weight: .semibold)))
            plane.shading = .color(.skySpot)
            var c = g
            c.translateBy(x: mid, y: max(11, y(up) - (n > 0 ? 9 : 4)))
            if let track, sin((track - bearing) * .pi / 180) < 0 { c.scaleBy(x: -1, y: 1) }
            c.draw(plane, at: .zero)
        }
        .frame(height: 112)
        .accessibilityHidden(true)
    }

    private static func fist(_ g: inout GraphicsContext, _ r: CGRect) {
        let k = r.width / 4
        var p = Path()
        p.addRoundedRect(in: CGRect(x: r.minX, y: r.minY + r.height * 0.14, width: r.width, height: r.height * 0.86), cornerSize: CGSize(width: r.height * 0.22, height: r.height * 0.22))
        for i in 0..<4 { p.addEllipse(in: CGRect(x: r.minX + CGFloat(i) * k, y: r.minY, width: k, height: r.height * 0.5)) }
        g.fill(p, with: .color(.white.opacity(0.24)))
        var lines = Path()
        for i in 0..<4 { lines.addArc(center: CGPoint(x: r.minX + (CGFloat(i) + 0.5) * k, y: r.minY + r.height * 0.24), radius: k / 2, startAngle: .degrees(180), endAngle: .degrees(0), clockwise: false) }
        lines.move(to: CGPoint(x: r.minX, y: r.minY + r.height * 0.24)); lines.addLine(to: CGPoint(x: r.minX, y: r.maxY - 2))
        lines.addLine(to: CGPoint(x: r.maxX, y: r.maxY - 2)); lines.addLine(to: CGPoint(x: r.maxX, y: r.minY + r.height * 0.24))
        lines.addRoundedRect(in: CGRect(x: r.minX + 1, y: r.minY + r.height * 0.56, width: r.width * 0.62, height: r.height * 0.26), cornerSize: CGSize(width: r.height * 0.13, height: r.height * 0.13))
        g.stroke(lines, with: .color(.white.opacity(0.92)), lineWidth: 1.2)
    }
}

struct SkyLookPanel: View {
    var sighting: SkySighting
    var miles: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .firstTextBaseline) {
                Text("Look \(SkyText.compass(sighting.bearingDeg))", comment: "Where to look for a plane, e.g. Look north-east")
                    .font(.system(size: 26, weight: .bold)).kerning(-0.8).minimumScaleFactor(0.7).lineLimit(1)
                Spacer(minLength: 8)
                Text(Fmt.walkDistance(meters: sighting.groundKm * 1_000, miles: miles)).font(.system(size: 20, weight: .bold)).kerning(-0.5).monospacedDigit()
            }
            Text(SkyWords.where_(sighting.elevationDeg)).font(.subheadline).foregroundStyle(.white.opacity(0.82))
            SkyLookStrip(bearing: sighting.bearingDeg, up: sighting.elevationDeg, track: sighting.plane.trackDeg)
        }
        .foregroundStyle(.white)
        .padding(18)
        .frame(maxWidth: .infinity, alignment: .leading)
        .skyGlass()
        .accessibilityElement(children: .combine)
    }
}

struct SkyNowPanel: View {
    var sighting: SkySighting
    var miles: Bool

    var body: some View {
        let p = sighting.plane
        VStack(alignment: .leading, spacing: 6) {
            SkyWords.doing(p, miles: miles).font(.system(size: 17)).foregroundColor(.white.opacity(0.84)).lineSpacing(3).fixedSize(horizontal: false, vertical: true)
            Text(verbatim: facts(p)).font(.footnote).foregroundStyle(.white.opacity(0.78)).fixedSize(horizontal: false, vertical: true)
        }
        .padding(.horizontal, 18).padding(.top, 44).padding(.bottom, 18)
        .frame(maxWidth: .infinity, alignment: .leading)
        .skyGlass(deep: true)
        .accessibilityElement(children: .combine)
    }

    private func facts(_ p: SkyPlane) -> String {
        var a: [String] = []
        if let t = p.trackDeg { a.append("\(Int(t.rounded()))°") }
        a.append(SkyText.elevation(sighting.elevationDeg))
        a.append(SkyText.category(SkyAircraftCategory.of(typeCode: p.typeCode)).lowercased())
        a.append(p.registration.map { String(localized: "registration \($0)") } ?? String(localized: "registration not reported"))
        return a.joined(separator: ", ")
    }
}

// MARK: - The plane itself

/// The picture behind the panels: the land under the plane from the map, and the plane close by, seen from your side.
struct SkyHeroBackdrop: View {
    var sighting: SkySighting
    var observer: Coord?
    var now: Date
    var weather: SkyWeather = .shot

    @State private var position: MapCameraPosition = .automatic
    @State private var camera: SkyMapCamera?
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    /// Where the plane sits, as a share of the height.
    static let spot = 0.31

    var body: some View {
        let p = sighting.plane, here = observer ?? p.coordinate, sun = SkyChart.sun(observer: here, date: now)
        GeometryReader { box in
            // The map is taller than the screen, so that its middle, where the camera looks, lies where the plane is.
            let tall = box.size.height * 1.42, top = box.size.height * Self.spot - tall / 2
            ZStack(alignment: .top) {
                MapReader { proxy in
                    Map(position: $position, interactionModes: []) {}
                        .mapStyle(.imagery(elevation: .realistic)).mapControlVisibility(.hidden)
                        .onMapCameraChange(frequency: .continuous) { c in
                            let next = SkyMapCamera.measured(c.camera, proxy, CGSize(width: box.size.width, height: tall), origin: here)
                            if next != camera { camera = next }
                        }
                }
                .overlay {
                    Color(red: 0.01, green: 0.03, blue: 0.1).opacity(0.5 * max(0, min(1, (4 - sun.elevationDeg) / 14)))
                    if let camera, let model = SkyPlaneModel.name(p.typeCode) {
                        SkyAirScene(camera: camera, planes: [.init(id: p.id, at: Self.ahead(camera), track: p.trackDeg ?? 270, climb: SkyWorldView.climb(p), model: model, chosen: true, yours: sighting.route?.isYours == true)],
                                    sun: sun, weather: SkyWeather(rain: weather.rain, cloud: 0), wide: min(box.size.width, 620) * 0.94)
                    }
                    if weather.rain > 0.02 { SkyRainGlass(rain: weather.rain, still: reduceMotion || ScreenshotScenario.calmMotion) }
                }
                .frame(height: tall).offset(y: top)
                if SkyPlaneModel.name(p.typeCode) == nil {
                    SkyAircraftGlyph(category: SkyAircraftCategory.of(typeCode: p.typeCode), tint: .white)
                        .frame(width: 150, height: 150).rotationEffect(.degrees((p.trackDeg ?? 0) - sighting.bearingDeg)).shadow(color: .black.opacity(0.35), radius: 14, y: 10)
                        .position(x: box.size.width / 2, y: box.size.height * Self.spot)
                }
                LinearGradient(stops: [.init(color: Color(red: 0.05, green: 0.11, blue: 0.23).opacity(0.5), location: 0), .init(color: .clear, location: 0.22), .init(color: .clear, location: 0.42),
                                       .init(color: Color(red: 0.07, green: 0.1, blue: 0.18).opacity(0.86), location: 1)], startPoint: .top, endPoint: .bottom)
            }
            .frame(width: box.size.width, height: box.size.height, alignment: .top).clipped()
        }
        .ignoresSafeArea()
        .allowsHitTesting(false)
        .accessibilityHidden(true)
        .onAppear { position = .camera(Self.camera(sighting)) }
    }

    /// Eight kilometres off and a little above, looking the way you look.
    static func camera(_ s: SkySighting, off: Double = 8, down: Double = 14) -> MapCamera {
        let d = down * .pi / 180, high = max(0.3, (s.plane.altitudeFt ?? 0) * 0.000_304_8) + off * sin(d), reach = high / tan(d)
        let ground = GeoMath.destination(from: s.plane.coordinate, bearingDeg: s.bearingDeg, distanceKm: reach - off * cos(d))
        return MapCamera(centerCoordinate: ground.cl, distance: high / sin(d) * 1_000, heading: s.bearingDeg, pitch: 90 - down)
    }

    /// On the line the camera looks along, so it is in the middle whatever tilt the map allowed.
    private static func ahead(_ c: SkyMapCamera) -> SkyMapCamera.Point {
        let f = c.frame
        return .init(east: f.eye.east + f.into.east * 8, up: f.eye.up + f.into.up * 8, north: f.eye.north + f.into.north * 8)
    }
}

// MARK: - Small pictures

/// The plane as you would see it from here, for the list. Drawn once for each way it can be turned, in steps.
struct SkyPlanePicture: View {
    var sighting: SkySighting
    @State private var picture: UIImage?

    var body: some View {
        let p = sighting.plane
        ZStack {
            if let model = SkyPlaneModel.name(p.typeCode) {
                let turn = Int(((((p.trackDeg ?? 0) - sighting.bearingDeg).truncatingRemainder(dividingBy: 360) + 360) / 6).rounded()) * 6 % 360, over = Int((sighting.elevationDeg / 6).rounded()) * 6
                Color.clear
                    .overlay { if let picture { Image(uiImage: picture).resizable().scaledToFit().transition(.opacity) } }
                    .task(id: "\(model)|\(turn)|\(over)") { picture = SkyPlanePictures.picture(model, accent: SkyAirScene.accent(id: p.id, yours: sighting.route?.isYours == true), turn: turn, over: over) }
            } else {
                SkyAircraftGlyph(category: SkyAircraftCategory.of(typeCode: p.typeCode), tint: .white).frame(width: 52, height: 52).rotationEffect(.degrees((p.trackDeg ?? 0) - sighting.bearingDeg)).opacity(0.86)
            }
        }
        .frame(width: 132, height: 78)
        .shadow(color: .black.opacity(0.34), radius: 7, y: 7)
        .accessibilityHidden(true)
    }
}

@MainActor enum SkyPlanePictures {
    /// How much of the model's longer side a picture from above shows.
    private static let room = 1.12
    private static var shadows: [String: (picture: UIImage, scale: CGFloat)] = [:]

    /// The model's shadow, and how big it is drawn beside a picture from above. The shadow files are 88 metres across.
    static func shadow(_ model: String) -> (picture: UIImage, scale: CGFloat)? {
        if let old = shadows[model] { return old }
        guard let p = UIImage(named: "\(model)-shadow.png"), let plane = SkyPlaneModel.node(model, accent: .white) else { return nil }
        let out = (picture: p, scale: CGFloat(88 / (plane.length * room)))
        shadows[model] = out
        return out
    }

    /// For a map: from above and a little behind the bottom of the screen, `turn` clockwise from its top.
    /// `light`: 0 by night, 1 with the sun low, 2 by day.
    static func above(_ model: String, accent: UIColor, turn: Int, light: Int) -> UIImage? {
        let key = "map|\(model)|\(accent.hashValue)|\(turn)|\(light)"
        if let old = made[key] { return old }
        guard let device = MTLCreateSystemDefaultDevice(), let plane = SkyPlaneModel.node(model, accent: accent) else { return nil }
        let r = renderer ?? SCNRenderer(device: device, options: nil); renderer = r
        let scene = SCNScene(), body = SCNNode(), eye = SCNNode(), sun = SCNNode(), sky = SCNNode()
        body.addChildNode(plane.node)
        body.simdOrientation = simd_quatf(angle: Float(-.pi / 2 - Double(turn) * .pi / 180), axis: [0, 1, 0])
        let e = 64 * Double.pi / 180, far = plane.length * 6
        eye.camera = SCNCamera(); eye.camera?.usesOrthographicProjection = true; eye.camera?.orthographicScale = plane.length * room / 2; eye.camera?.zNear = 1; eye.camera?.zFar = 5_000
        eye.simdPosition = [0, Float(sin(e) * far), Float(cos(e) * far)]; eye.simdLook(at: .zero, up: [0, 1, 0], localFront: [0, 0, -1])
        sun.light = SCNLight(); sun.light?.type = .directional; sun.light?.intensity = [560, 1_050, 1_250][light]
        sun.light?.color = [UIColor(red: 0.78, green: 0.86, blue: 1, alpha: 1), UIColor(red: 1, green: 0.78, blue: 0.55, alpha: 1), UIColor(red: 1, green: 0.96, blue: 0.9, alpha: 1)][light]
        sun.simdPosition = light == 1 ? [-10, 5, -3] : [-6, 10, -5]; sun.simdLook(at: .zero, up: [0, 1, 0], localFront: [0, 0, -1])
        sky.light = SCNLight(); sky.light?.type = .ambient; sky.light?.intensity = [300, 420, 520][light]; sky.light?.color = UIColor(red: 0.82, green: 0.89, blue: 1, alpha: 1)
        scene.lightingEnvironment.contents = SkyAirScene.air(up: [-8, 4, 45][light], towards: SIMD3(-0.5, 0.7, -0.5), rain: 0); scene.lightingEnvironment.intensity = 1.1
        scene.background.contents = UIColor.clear
        for n in [body, eye, sun, sky] { scene.rootNode.addChildNode(n) }
        r.scene = scene; r.pointOfView = eye
        let out = r.snapshot(atTime: 0, with: CGSize(width: 312, height: 312), antialiasingMode: .multisampling4X)
        if made.count > 240 { made.removeAll() }
        made[key] = out
        return out
    }

    private static var made: [String: UIImage] = [:]
    private static var renderer: SCNRenderer?

    static func picture(_ model: String, accent: UIColor, turn: Int, over: Int) -> UIImage? {
        let key = "\(model)|\(accent.hashValue)|\(turn)|\(over)"
        if let old = made[key] { return old }
        guard let device = MTLCreateSystemDefaultDevice(), let plane = SkyPlaneModel.node(model, accent: accent) else { return nil }
        let r = renderer ?? SCNRenderer(device: device, options: nil); renderer = r
        let scene = SCNScene(), body = SCNNode(), eye = SCNNode(), sun = SCNNode(), sky = SCNNode()
        body.addChildNode(plane.node)
        // The nose is at -x: turned so that 0 flies away from you and 90 to the right.
        body.simdOrientation = simd_quatf(angle: Float(-.pi / 2 - Double(turn) * .pi / 180), axis: [0, 1, 0])
        let (lo, hi) = plane.node.boundingBox, reach = Double(max(hi.x - lo.x, hi.z - lo.z)), e = Double(max(-2, min(38, over))) * .pi / 180, far = reach * 2.72
        eye.camera = SCNCamera(); eye.camera?.fieldOfView = 14; eye.camera?.projectionDirection = .vertical; eye.camera?.zNear = 1; eye.camera?.zFar = 5_000
        eye.simdPosition = [0, Float(-sin(e) * far), Float(cos(e) * far)]; eye.simdLook(at: .zero, up: [0, 1, 0], localFront: [0, 0, -1])
        sun.light = SCNLight(); sun.light?.type = .directional; sun.light?.intensity = 1_150; sun.light?.color = UIColor(red: 1, green: 0.95, blue: 0.88, alpha: 1); sun.simdPosition = [-7, 9, 8]; sun.simdLook(at: .zero, up: [0, 1, 0], localFront: [0, 0, -1])
        sky.light = SCNLight(); sky.light?.type = .ambient; sky.light?.intensity = 520; sky.light?.color = UIColor(red: 0.86, green: 0.91, blue: 1, alpha: 1)
        scene.lightingEnvironment.contents = SkyAirScene.air(up: 40, towards: SIMD3(-0.5, 0.65, 0.57), rain: 0); scene.lightingEnvironment.intensity = 1
        scene.background.contents = UIColor.clear
        for n in [body, eye, sun, sky] { scene.rootNode.addChildNode(n) }
        r.scene = scene; r.pointOfView = eye
        let out = r.snapshot(atTime: 0, with: CGSize(width: 396, height: 234), antialiasingMode: .multisampling4X)
        if made.count > 240 { made.removeAll() }
        made[key] = out
        return out
    }
}
