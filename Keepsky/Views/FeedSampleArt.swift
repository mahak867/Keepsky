import SwiftUI

// Stand-ins for people's photos in the local feed, screenshots and UI tests: six real photos in FeedSamples.xcassets,
// each in its own light so layouts can be judged with variety. Sources and licences are in THIRD_PARTY_NOTICES.md.
//
//   0  sunrise past a wing          3  a plane parked at sunset
//   1  Tokyo Bay at night           4  the Swiss Alps in snow
//   2  a wing over clouds           5  a rocky coast past an engine

struct SampleFlightArt: View {
    var index: Int

    static let sceneCount = 6

    /// The scene for an index, wrapping (and safe for negative numbers).
    static func scene(for index: Int) -> Int {
        ((index % sceneCount) + sceneCount) % sceneCount
    }

    var body: some View {
        // The clear colour takes the frame it is given; the photo fills it and is cropped, never stretched.
        Color.clear
            .overlay { Image("FeedSample-\(Self.scene(for: index))").resizable().scaledToFill() }
            .clipped()
            .accessibilityHidden(true)
    }
}
