import SwiftUI

/// The privacy policy inside the app (App Review guideline 5.1.1(i) asks for it to be easy to reach). The same
/// policy as docs/PRIVACY.md, in plain language and without its placeholders, with links to the online copy and the
/// developer's contact address (`AppLinks`). Opened from Settings › About, the feed rules and the feed's menu.
enum PrivacyPolicy {
    /// One titled part of the policy; each paragraph is one string in the catalog.
    struct Part: Identifiable, Equatable {
        var id: String
        var title: String
        var paragraphs: [String]
    }

    /// The public server's host name, as the policy shows it.
    static var serverHost: String { URL(string: AppLinks.publicServer)?.host ?? AppLinks.publicServer }

    static var parts: [Part] {
        [
            Part(id: "short", title: String(localized: "In short"), paragraphs: [
                String(localized: "Keepsky has no ads, no analytics, no tracking and no sign-in. Your flights stay on your device. The app talks to public weather services to show live data, and to a Keepsky server to look flights up and for sync, live pages and the flight feed."),
            ]),
            Part(id: "device", title: String(localized: "On your device"), paragraphs: [
                String(localized: "Your flights, trips, notes, seat numbers, booking codes, Passport stats, badges, prints and recorded flight tracks stay on your device, with your settings and alert history. The app's own random keys are kept in the iOS Keychain."),
                String(localized: "They leave it only for what you look up, share, sync or back up. The keys can stay in the Keychain after you delete the app."),
                String(localized: "Calendar, camera, motion sensors, photos and text you paste are read on the device only: to find flights and add events to your calendar, scan a boarding pass, tilt the keepsake pass and read confirmation emails. Saving a print uses add-only access to Photos, so the app can't see your library."),
                String(localized: "Your location is used on the device to work out when to leave for the airport; Apple Maps gets it to work out the travel time. Keepsky never stores where you are or a history of it, and the Keepsky server never gets it. It gets a place only if you share where a photo was taken."),
                String(localized: "Maps, directions and phrase translation come from Apple, under Apple's privacy policy."),
            ]),
            Part(id: "services", title: String(localized: "Public services the app contacts"), paragraphs: [
                String(localized: "To show live data, Keepsky calls these services directly from your device: NOAA and the FAA for weather and US delays; Open-Meteo for the weather when you land; OpenStreetMap servers for gates and airport places; and Nager.Date for public holidays."),
                String(localized: "Each one sees only what the request needs (airport codes or a map area) and your IP address, as with any website. Keepsky sends them no name, account, device ID or advertising ID. Each service has its own privacy policy."),
                String(localized: "A calendar address you paste is asked for new flights. That site sees your IP address too."),
            ] + (LivePlanes.allowed ? [String(localized: "This version shows live planes. Keepsky asks adsb.fi, adsb.lol and the OpenSky Network for their positions, and adsbdb for the aircraft. While the sky view is open, your position, rounded to about 10 metres, goes to adsb.fi. The camera and motion sensors point the labels; nothing is recorded.")] : [])),
            Part(id: "server", title: String(localized: "The Keepsky server"), paragraphs: [
                String(localized: "Flight lookups, the flight feed, friends, live pages, sync, server flight checks and email import need a Keepsky server. The app comes set to the developer's server, \(serverHost). It contacts that server only when you look up or follow a flight or use the feed, friends, comparing, a live page or sync, and then to send a post that was waiting and to keep shared totals, live pages and synced flights up to date."),
                String(localized: "To look up or follow a flight, the app sends its number and date, an airport code or an aircraft registration to the Keepsky server, with a random key made for this only. The server asks AeroDataBox, which doesn't learn who asked. It keeps the answer for at most 7 days for others who ask the same, without noting who asked. It counts how much each key and IP address asks: the daily counts go after about 2 days, the monthly ones when the month is over."),
                String(localized: "Your flights are not synced, and server flight checks and email import stay off, until you turn sync on in Settings. There you can also use your own server instead, or none."),
                String(localized: "Synced flights and live pages are encrypted on your device with keys the server never has, so it can't read them. An email you forward for import is read by the server in memory: it encrypts the flights it finds so that only your devices can open them, and doesn't keep the email. For flights you ask the server to watch, it keeps the flight number, date and times until 6 hours after the scheduled landing."),
                String(localized: "While sync is on, the server also checks your upcoming flights, unless you switch off Let my server check my flights. Flights found in emails can hold a seat or booking code; they are deleted once your app has them, or after 30 days."),
                String(localized: "The flight feed is public to everyone on the same server. The server keeps your display name and a random account ID (no email, phone number or password), the bio, home airport and picture you add to your profile, your posts with their photo, caption and flight, and your comments, likes, follows, blocks and reports. Photos are re-encoded on your device first, which removes their camera details and where they were taken. Your seat, booking code and notes are never sent."),
                String(localized: "Your profile shows the totals and routes your posts add up to, and who follows whom. A private profile shows them only to the people you follow. If you switch on Share where it was taken for a photo, the place, to about 10 metres, goes with it and anyone can see it."),
                String(localized: "Your routes, in the feed, sends the server up to 40 airport pairs you have flown, without dates or flight numbers, to find posts on them. The server doesn't store them. Once you have a feed account, the app also asks the server for news on your posts."),
                String(localized: "Friends are people who follow each other. Your invite link works for 7 days and shows your name and picture to whoever opens it. When you ask a friend to compare, or say yes to one who asks, your device sends totals it worked out (flights, distance, hours, airports, countries and longest flight) and the names of the countries, never the flights themselves. Neither of you sees the other's until both have said yes. Those totals are deleted when you stop comparing with everyone."),
                String(localized: "To keep the feed safe, new posts may be checked automatically for spam and offensive words, reported posts are reviewed by the developer, and an optional helper may make thumbnails of new photos on a rented cloud server. To stop abuse, the server counts requests per IP address and device key and keeps those counts for about 2 days. The server is hosted on Cloudflare."),
            ]),
            Part(id: "keeping", title: String(localized: "Keeping and deleting data"), paragraphs: [
                String(localized: "Anything on your device stays until you delete it or the app. Synced data is removed after 400 days without an update, or at once with Delete my data from the server in Settings. Live pages end 6 hours after landing, or when you stop sharing."),
                String(localized: "Feed posts and comments stay until you delete them. Delete my feed account, in the flight feed's account menu, removes your account and everything it posted at once. Content removed by a moderator is deleted within 30 days, and photos uploaded but never posted within a day."),
                String(localized: "A feed account belongs to the device that made it and any devices you link to it; for those, the server also keeps the name each one gives itself, which only your own devices see. Delete the account in the app before you delete the app from all of them. If you can't, write to the address below with your display name and the posts, and they will be removed."),
            ]),
            Part(id: "sharing", title: String(localized: "Sharing and selling"), paragraphs: [
                String(localized: "Your data is never sold, shared for advertising, or used to track you across apps or websites. It is shared only with the companies that run the server for the app (Cloudflare, and Oracle Cloud if the optional helper is on), with those that carry our email if you write to us, and when the law requires it."),
            ]),
            Part(id: "children", title: String(localized: "Children"), paragraphs: [
                String(localized: "Keepsky is not made for children under 13, and the flight feed must not be used by anyone under 13. If you believe a child has posted to the feed, write to the address below and the account will be deleted."),
            ]),
            Part(id: "rights", title: String(localized: "Your rights"), paragraphs: [
                String(localized: "Depending on where you live, you may have the right to access, correct or delete your data, or to object to how it is used. Most of it is on your device and in your hands. For anything on a server, use the delete options in the app or write to the address below; you will get an answer within 30 days. You can also complain to your local data protection authority."),
            ]),
            Part(id: "safety", title: String(localized: "Keeping data safe"), paragraphs: [
                String(localized: "Connections use HTTPS, and keys on your device are kept in the Keychain."),
            ]),
            Part(id: "changes", title: String(localized: "Changes to this policy"), paragraphs: [
                String(localized: "If this policy changes, the online copy is updated, and significant changes are mentioned in the app's release notes."),
            ]),
        ]
    }
}

struct PrivacyPolicyView: View {
    var body: some View {
        List {
            ForEach(PrivacyPolicy.parts) { part in
                PrivacyPolicyPartSection(part: part)
            }
            PrivacyContactSection()
        }
        .readableList(background: Color(.systemGroupedBackground))
        .navigationTitle(Text(String(localized: "Privacy policy")))
        .navigationBarTitleDisplayMode(.inline)
        .accessibilityIdentifier("privacy.screen")
    }
}

private struct PrivacyPolicyPartSection: View {
    let part: PrivacyPolicy.Part

    var body: some View {
        Section {
            ForEach(part.paragraphs, id: \.self) { paragraph in
                Text(paragraph)
                    .font(.subheadline)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.vertical, 2)
            }
        } header: {
            Text(part.title).accessibilityAddTraits(.isHeader)
        }
    }
}

/// The developer's address, the online copy of the policy and the support page.
private struct PrivacyContactSection: View {
    var body: some View {
        Section {
            if let mail = AppLinks.mail(subject: String(localized: "Keepsky privacy question")) {
                Link(destination: mail) {
                    Label {
                        Text(verbatim: AppLinks.contactEmail)
                    } icon: {
                        Image(systemName: "envelope")
                    }
                }
                .accessibilityIdentifier("privacy.contact")
            }
            Link(destination: AppLinks.privacyPolicy) {
                Label(String(localized: "Read the policy online"), systemImage: "safari")
            }
            Link(destination: AppLinks.support) {
                Label(String(localized: "Support website"), systemImage: "questionmark.circle")
            }
        } header: {
            Text(String(localized: "Contact")).accessibilityAddTraits(.isHeader)
        } footer: {
            Text(String(localized: "Questions and deletion requests go to the developer at this address."))
        }
    }
}

/// Settings › About: the privacy policy, a mail to the developer and the support page.
struct SettingsHelpRows: View {
    var body: some View {
        NavigationLink {
            PrivacyPolicyView()
        } label: {
            Label(String(localized: "Privacy policy"), systemImage: "lock.shield")
        }
        .accessibilityIdentifier("settings.privacy")
        if let mail = AppLinks.mail(subject: String(localized: "Keepsky support")) {
            Link(destination: mail) {
                Label(String(localized: "Contact the developer"), systemImage: "envelope")
            }
            .accessibilityIdentifier("settings.contact")
        }
        Link(destination: AppLinks.support) {
            Label(String(localized: "Support website"), systemImage: "questionmark.circle")
        }
        .accessibilityIdentifier("settings.support")
    }
}
