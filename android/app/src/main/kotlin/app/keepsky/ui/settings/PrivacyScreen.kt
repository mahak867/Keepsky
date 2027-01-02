package app.keepsky.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import app.keepsky.core.i18n.tr
import app.keepsky.ui.kit.KeepskyCard
import app.keepsky.ui.kit.LinkRow
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.SectionTitle
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.theme.Keepsky

/** One titled part of the policy. */
class PolicyPart(val title: String, val paragraphs: List<String>)

/** What is true of this app, in the iPhone app's words wherever both do the same. Change it together with `docs/PRIVACY.md`. */
fun privacyPolicy(host: String = "keepsky.mahakf.xyz"): List<PolicyPart> = listOf(
    PolicyPart(tr("In short"), listOf(
        tr("Keepsky has no ads, no analytics, no tracking and no sign-in. Your flights stay on your device. The app talks to public weather services to show live data, and to a Keepsky server to look flights up and for sync, live pages and the flight feed."),
    )),
    PolicyPart(tr("On your device"), listOf(
        tr("Your flights, trips, notes, seat numbers, booking codes, hotel addresses, badges and prints stay on your device, with your settings. They leave it only for what you look up, share or sync, and the address never does. Deleting the app deletes them."),
        tr("Your calendar, a boarding pass you photograph, files you open and text you share with Keepsky are read on the device only, to find flights. None of them is kept or sent. Keepsky never asks for your location."),
        tr("Directions and events open in the map and calendar apps you have, under those apps' own policies."),
    )),
    PolicyPart(tr("Public services the app contacts"), listOf(
        tr("To show live data, Keepsky calls these services directly from your device: NOAA and the FAA for weather and US delays; Open-Meteo for the weather when you land; OpenStreetMap servers for gates and airport places; and Nager.Date for public holidays."),
        tr("Each one sees only what the request needs (airport codes or a map area) and your IP address, as with any website. Keepsky sends them no name, account, device ID or advertising ID. Each service has its own privacy policy."),
    )),
    PolicyPart(tr("The Keepsky server"), listOf(
        tr("Flight lookups, the flight feed, friends, live pages and sync need a Keepsky server. The app comes set to the developer's server, %@. It contacts that server only when you look up or follow a flight or use the feed, friends, comparing, a live page or sync, and then to send a post that was waiting and to keep shared totals, live pages and synced flights up to date.", host),
        tr("To look up or follow a flight, the app sends its number and date, an airport code or an aircraft registration to the Keepsky server, with a random key made for this only. The server asks AeroDataBox, which doesn't learn who asked. It keeps the answer for at most 7 days for others who ask the same, without noting who asked. It counts how much each key and IP address asks: the daily counts go after about 2 days, the monthly ones when the month is over."),
        tr("Sky is a page of Keepsky's website, shown inside the app and loaded when you open it. The page gets the code of the airport your next trip starts from, and whether you use miles, to show the sky and the weather there. It gets none of your flights, and Keepsky doesn't ask where you are."),
        tr("Your flights are not synced until you turn sync on in Settings. Synced flights and live pages are encrypted on your device with keys the server never has, so it can't read them."),
        tr("The flight feed is public to everyone on the same server. The server keeps your display name and a random account ID (no email, phone number or password), the bio, home airport and picture you add to your profile, your posts with their photo, caption and flight, and your comments, likes, follows, blocks and reports. Photos are re-encoded on your device first, which removes their camera details and where they were taken. Your seat, booking code and notes are never sent."),
        tr("Your profile shows the totals and routes your posts add up to, and who follows whom. A private profile shows them only to the people you follow."),
        tr("Your routes, in the feed, sends the server up to 40 airport pairs you have flown, without dates or flight numbers, to find posts on them. The server doesn't store them. Once you have a feed account, the app also asks the server for news on your posts."),
        tr("Friends are people who follow each other. Your invite link works for 7 days and shows your name and picture to whoever opens it. When you ask a friend to compare, or say yes to one who asks, your device sends totals it worked out (flights, distance, hours, airports, countries and longest flight) and the names of the countries, never the flights themselves. Neither of you sees the other's until both have said yes. Those totals are deleted when you stop comparing with everyone."),
        tr("If you buy Premium, Google Play handles the payment. Keepsky never sees your card. The server gets the purchase's number from Google Play, to check it and to open Premium on your linked devices."),
        tr("To keep the feed safe, new posts may be checked automatically for spam and offensive words, reported posts are reviewed by the developer, and an optional helper may make thumbnails of new photos on a rented cloud server. To stop abuse, the server counts requests per IP address and device key and keeps those counts for about 2 days. The server is hosted on Cloudflare."),
    )),
    PolicyPart(tr("Keeping and deleting data"), listOf(
        tr("Anything on your device stays until you delete it or the app. Synced data is removed after 400 days without an update, or at once with Delete my data from the server in Settings. Live pages end 6 hours after landing, or when you stop sharing."),
        tr("Feed posts and comments stay until you delete them. Delete my feed account, in Settings, removes your account and everything it posted at once. Content removed by a moderator is deleted within 30 days, and photos uploaded but never posted within a day."),
        tr("A feed account belongs to the device that made it and any devices you link to it; for those, the server also keeps the name each one gives itself, which only your own devices see. Delete the account in the app before you delete the app from all of them. If you can't, write to the address below with your display name and the posts, and they will be removed."),
    )),
    PolicyPart(tr("Sharing and selling"), listOf(
        tr("Your data is never sold, shared for advertising, or used to track you across apps or websites. It is shared only with the companies that run the server for the app (Cloudflare, and Oracle Cloud if the optional helper is on), with those that carry our email if you write to us, and when the law requires it."),
    )),
    PolicyPart(tr("Children"), listOf(
        tr("Keepsky is not made for children under 13, and the flight feed must not be used by anyone under 13. If you believe a child has posted to the feed, write to the address below and the account will be deleted."),
    )),
    PolicyPart(tr("Your rights"), listOf(
        tr("Depending on where you live, you may have the right to access, correct or delete your data, or to object to how it is used. Most of it is on your device and in your hands. For anything on a server, use the delete options in the app or write to the address below; you will get an answer within 30 days. You can also complain to your local data protection authority."),
    )),
    PolicyPart(tr("Keeping data safe"), listOf(tr("Connections are encrypted, and the app's own keys are kept in the phone's protected storage."))),
    PolicyPart(tr("Changes to this policy"), listOf(tr("If this policy changes, the online copy is updated, and significant changes are mentioned in the app's release notes."))),
)

@Composable
fun PrivacyScreen(nav: Navigator) {
    val c = Keepsky.colors
    val device = LocalDevice.current
    SettingsPage(tr("Privacy policy"), nav) {
        for (part in privacyPolicy()) KeepskyCard {
            SectionTitle(part.title)
            for (text in part.paragraphs) Text(text, style = MaterialTheme.typography.bodyMedium, color = c.ink)
        }
        Group(tr("Contact"), tr("Questions and deletion requests go to the developer at this address.")) {
            LinkRow(CONTACT, { device.writeMail(CONTACT, tr("Keepsky privacy question")) }, icon = Icons.Rounded.Mail)
            LinkRow(tr("Read the policy online"), { device.openUrl("https://keepsky.mahakf.xyz/privacy") }, icon = Icons.Rounded.Public)
        }
    }
}

private const val CONTACT = "keepsky@mahakf.xyz"
