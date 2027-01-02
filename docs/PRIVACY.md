# Keepsky privacy policy

_Last updated: January 2, 2027_

Keepsky is a flight tracker for iPhone, iPad, Apple Watch, Mac, Android and the web. It is made by Mahak Fahad ("we", "us"). This page says what Keepsky keeps on your device, what it sends elsewhere and why, how long anything is kept, and how to delete it.

The short version:

- No ads, no analytics, no tracking. We don't sell your data.
- You can use the flight tracker without an account. Your flights are kept on your device.
- To look a flight up, the app asks a Keepsky server, which asks a flight-data company for it. This isn't switched on yet. For weather, holidays and airport places, it asks public services directly.
- The flight feed, friends, comparing, sync and live pages use the Keepsky server too. What you post in the feed is public. Synced flights and live pages are encrypted first, so the server can't read them.

Questions or deletion requests: [keepsky@mahakf.xyz](mailto:keepsky@mahakf.xyz).

Not every app has every feature. Where something exists only in some of them, this page says so. "iPhone and iPad" means the App Store version. Test versions that we hand out can also show live planes; section 1 (Location) and section 2 say what those send. The Android app isn't released yet; what it says about Android describes the version being built.

**What is running on January 2, 2027.** Flight lookups through our server (section 3) are written, but not switched on yet. Until they are, the server asks AeroDataBox nothing for you, and you type a flight's times in. The apps aren't in any store yet either. Test versions handed out before today work differently in one way: with an AeroDataBox key of your own, they ask AeroDataBox directly from your device, with that key, and you can choose to store the key on our server, encrypted, so that it can check your synced flights. We will update this paragraph when the lookups start.

## 1. What stays on your device

These stay on your device, except the details needed to look a flight up (section 3), and what you share, sync or back up:

- Your flights, trips, notes, seat numbers, booking codes, Passport totals, badges, prints, keepsake passes and recorded flight tracks.
- Your settings and alert history. Alerts are made on the device.
- The app's own random keys, for lookups, the feed and sync. On iPhone, iPad and Mac they are in the Keychain, where they may stay after you delete the app. On Android they are encrypted with a key held in the phone's own key store. On the web, the sync key is in the browser's storage for this site, and the key for the feed and lookups is in a cookie (section 5).

If you use iCloud Backup or a computer backup, Apple's backup can include the app's data, under your own settings. The Android app is left out of Android's backups.

The iPhone and iPad app asks for these only when you use the feature:

- **Calendar.** Read on the device to find flights, and to add or update flight events if you ask. It isn't uploaded. On the web, Add to calendar makes a file on your device, or opens Google Calendar with the flight filled in: Google gets those details only when you tap that button.
- **Camera.** Scans the barcode on a boarding pass and the code that links another device. Nothing is recorded or uploaded.
- **Motion sensors.** Tilt the keepsake pass as you move the phone. Not stored or sent.
- **Notifications and alarms.** Made on the device. Nothing about them is sent.
- **Photos.** A boarding-pass screenshot you pick is read on the device. Saving a print uses add-only access, so the app can't see your library. A photo you pick for a feed post is covered in section 3.
- **Text and files you add** (confirmation emails, PDFs, calendar files) are read on the device. On iOS 26 and later, Apple's on-device model may help read them. That also runs on the device.
- **Search, Siri and Handoff.** Your flights are listed in the device's own search, so that Spotlight and Siri can find them. Handoff passes the flight you have open to your own nearby Apple devices.

**Location.** We never store where you are or keep a history of it, and your position never goes to our server from the iPhone, iPad, Mac or Android app. The one place that can reach our server is where a photo was taken, if you choose to share that with a post (section 3).

- *When to leave (iPhone and iPad).* Used on the device. Apple Maps gets your position and the airport's to work out the travel time.
- *Sky, "What's that plane?" (test versions only, not the App Store version).* While that screen is open, your position, rounded to about 10 metres, goes straight from your device to adsb.fi, a public plane-position service, which answers with the planes near you. If you turned off Precise Location for Keepsky, only an approximate position is sent. You can turn live positions off in Settings. Camera and motion sensors then also point the plane labels; nothing is recorded.
- *The web app.* It asks your browser for your position only when you press a button. On the satellite globe the position stays in the page and is gone when you close it. In the sky view, if live planes are switched on for the site, a spot rounded to about one kilometre goes through our server to adsb.fi. Our server doesn't store it, beyond a copy of the answer for that spot for a few seconds. You can pick an airport instead. If you turn on the camera or compass there, both stay in the page.
- *Mac and Android.* These apps don't ask for your location.

## 2. Other services the apps ask

To show live data, the apps ask these services directly from your device. Each one sees the request below and your IP address, as any website does. Keepsky sends them no name, account, device ID or advertising ID.

| Service | What is sent | Why | Which apps |
| --- | --- | --- | --- |
| adsb.fi and OpenSky Network (on by default), adsb.lol (off by default) | A plane's transponder code or a map area; for the sky view, your position and a search radius, to adsb.fi only | Live plane positions | Test versions for iPhone, iPad and Android, not the App Store version |
| adsbdb.com (can be switched off in Settings) | A plane's transponder code | Aircraft type and airline | Test versions for iPhone and iPad, not the App Store version |
| aviationweather.gov and FAA NAS Status | Airport codes or an area along the route | Weather, hazards, US airport delays | iPhone, iPad |
| Open-Meteo | The arrival airport's position | Weather when you land | iPhone, iPad |
| OpenStreetMap server overpass.private.coffee | An airport's code or the area around it | Gates and places in the airport guide | iPhone, iPad |
| nagerholidays.com (Nager.Date) | A country code and a year | Public holiday warnings | iPhone, iPad |
| A calendar address you paste (for example an airline's or TripIt's) | A request for that calendar | New flights from that calendar | iPhone, iPad |

Maps, directions and travel times come from Apple Maps, and phrase translation from Apple's Translation framework, on iPhone and iPad. Apple handles those under [Apple's privacy policy](https://www.apple.com/legal/privacy/).

The web app draws its own maps, so no map company sees what you look at. Airport codes go through our server to aviationweather.gov for the weather.

Each service has its own privacy policy. Links you tap (a ride app, an airline's site, a web search, WhatsApp or Telegram) open that app or site only when you tap them.

## 3. The Keepsky server

Flight lookups, the feed, friends, comparing, sync, server flight checks, email import and live pages need a Keepsky server. We run one at keepsky.mahakf.xyz, hosted on Cloudflare. The web app uses it. The iPhone and iPad app comes set to it, and contacts the server only when you look up or follow a flight, or use the feed, friends, comparing, a live page or sync, and for what follows from that: to send a post that was waiting for a connection, to look for news on your posts, and to keep shared totals, live pages and synced flights up to date. In the iPhone, iPad, Mac and Android apps you can enter the address of a server you run yourself instead; then you control that data, and this section describes what the software does. With no server address set, nothing is sent to one.

**Flight lookups.** When you look up or follow a flight, open an airport's board or see where your plane is coming from, the app sends the flight's number and date, an airport code or an aircraft registration to our server, with a random key that your device made for this only (on the web, the browser's feed key). Our server asks AeroDataBox, a flight-data company, for the answer. AeroDataBox gets the question, never who asked, your IP address or your key. The server keeps the answer for at most 7 days, so that it can give it to others who ask the same. Nothing in it says who asked. So that the lookups last for everyone, the server counts how many each key (as a hash) and each IP address uses: the daily counts are deleted after about 2 days, the monthly count when the month is over. If lookups aren't switched on, or are used up for the month, the app says so and you can type the times in.

**Your feed account.** Reading the feed needs no account. Your device makes a random feed key and sends it with each request; the server never stores the key itself, only a one-way hash of it: for about 2 days in its counters (below), and with your account once you make one. There is no email address, phone number or password. When you pick a display name, the server stores:

- the name, a random account number and the date;
- what you add to your profile: a short bio, a home airport, a picture, and whether the profile is private;
- if you link more devices, a hash of each device's key and the name it gave itself (such as "iPhone" or a phone's model). Only your own devices can see those names. A linking code works once and for 5 minutes.

The feed key is separate from your sync key, so nothing on the server links your posts to your synced flights.

**What you post is public.** Anyone who uses the feed can see it, on the web too. The server stores:

- your posts: the photo, the caption, and the flight you tag (number, airline, route, aircraft, registration, date). The photo is made again on your device before upload, which leaves out its camera details and where it was taken. On iPhone and iPad you can switch on "Share where it was taken" for a photo; it is off each time. Then the place, to about 10 metres, goes with the photo and anyone can see it. Your seat, booking code and notes are never sent;
- your comments, likes, follows and blocks;
- reports you make (the reason and an optional note), which only we see;
- a list of what happened on your posts, for your activity page.

Your profile shows your follower lists and the totals and routes that your posts add up to. The server also uses your home airport and the routes of your posts to suggest people to follow. A private profile hides the follower lists, totals, routes and home airport from everyone except the people you follow. It doesn't hide your posts.

"Your routes" sends the server up to 40 airport pairs you have flown, without dates or flight numbers, to find posts on them. The server uses them to answer and doesn't store them. "For you" puts posts in order using what the server already has: who you follow, and what you like and post. It isn't used for anything else.

**Friends and comparing.** A friend is someone who follows you and whom you follow. Your invite link or code works for 7 days and shows your name and picture to whoever opens it; someone who uses it waits for your yes. When you ask a friend to compare, or say yes to one who asks, your device sends totals it worked out: number of flights, distance, hours, airports, countries and longest flight, for all time and for this year, and the names of the countries. Neither of you sees the other's until you have both said yes. Then your friend sees the totals and only the countries you have both been to. Your flights themselves aren't sent. The totals are deleted when you stop comparing with everyone.

**Sending a flight to a friend.** A follow link or an AirDrop file holds the flight itself (and your name, if you set one) and goes straight from you to them, not through our server. If you have made a live page for that flight, its link goes along. Your seat and booking code are left out.

**Sync (iPhone, iPad, Mac and web).** Off until you turn it on. Your flights and settings are encrypted on your device before upload, with a key the server never gets. The server stores the encrypted copy, its size and time, filed under a one-way hash. It can't read it. Anyone you give your sync key can. The Mac app only reads the synced copy.

**Server flight checks (iPhone and iPad, only with sync on).** When you turn sync on, the server can check your upcoming flights for you. "Let my server check my flights" starts switched on; switch it off if you don't want this. While it is on, the server stores, for each of those flights, the flight number, the date and the departure and arrival times in readable form, with the answers it gets from AeroDataBox. Unlike the synced copy, these can be read by the server. They are deleted 6 hours after the scheduled landing.

**Email import (where the server offers it).** A booking email you forward to your import address reaches the server as ordinary email, through Cloudflare. The server reads it in memory, takes out the flights (which can include a seat and booking code), encrypts them so that only your devices can open them, and doesn't keep the email. The encrypted result is deleted when your app imports it, and after 30 days at most.

**Live pages.** A shared flight page holds an encrypted summary of one flight. The key is in the part of the link after `#`, which browsers don't send to the server. Anyone with the whole link can open the page. The server can read when the page ends, which tells it about when the flight lands. The page is deleted 6 hours after the flight lands, or when you stop sharing.

A link made in the web app also stores a picture of the flight (its route, times and gate) and one line with its number and cities, so that a chat can show a preview. These two are not encrypted. They hold no seat, booking code or notes, search engines are told not to list them, and they are deleted with the page.

**Early access list (web).** If you leave your email on the early access page, the server stores the email, whether you chose the free version or Premium, what you said you would pay a month, whether you would use Keepsky and whether you would chip in, if you answered those, and when you joined. We use it only to tell you when Keepsky and Premium are ready and to give you your early discount. Joining costs nothing and takes no payment details. It isn't linked to a feed account or to synced flights.

**Keeping the feed safe.** Text is checked for offensive words and web links when you post it. Things reported by several people are hidden until we have looked. We read reports and the posts, comments and profiles they are about. If we run our optional helper, new feed photos and text are also processed on a server we run at Oracle Cloud, which makes small versions of the photos and checks for spam.

**Counters.** To stop abuse, the server counts requests, joins, posts and the like for each IP address (or network) and for each device key or account. A counter holds the address, or a hash of the key, and a number, not what you asked for. It is deleted within about 2 days; the counts that keep the whole service within its limits, within about 4. The server's own code doesn't log requests or their contents. Cloudflare handles every request under [its own privacy policy](https://www.cloudflare.com/privacypolicy/).

**Payments.** Nothing is for sale in Keepsky at the moment. If our website links to a page for supporting the project, that page belongs to the payment company named on it: it handles your payment details under its own policy, and we see what it shows us about the payment (such as your name, contact details and the amount), never your card number. If we start selling anything, we will update this policy first.

## 4. How long data is kept, and how to delete it

| Data | Kept | How to delete it |
| --- | --- | --- |
| Anything on your device | Until you delete it. The app's keys in the iPhone's Keychain may outlast it | In the app, or delete the app. On the web: Settings › Erase flights from this browser |
| Synced flights and settings | Until you delete them, or 400 days without an update | iPhone and iPad: Settings › Sync and email import › Delete my data from the server. If you sync only on the web, email us |
| An import address | Until you delete it. It doesn't expire by itself | Delete my data from the server |
| Answers to flight lookups, without who asked | 7 days at most | They go by themselves |
| How many lookups a key or an IP address used | About 2 days; the count per key for a month, until the month is over | They go by themselves |
| Watched flights | Until 6 hours after the scheduled landing | Turn off server checks, or as above |
| Flights found in forwarded emails | Until your app imports them, 30 days at most | As above |
| Live pages, and their preview pictures | Until 6 hours after landing | Stop sharing (on the web: Switch off) |
| Feed posts and comments | Until you delete them | Delete post or Delete comment |
| Your activity list | 90 days | Goes with your feed account |
| Invite codes, friend requests, comparing totals | Codes stop working after 7 days. Requests until answered. Totals until you stop comparing with everyone | Not now, or Stop comparing; all of it goes with your feed account |
| Your feed account and everything it posted | Until you delete it | Delete my feed account, in the feed's account menu (iPhone, iPad); Delete account, in Settings (Android, web) |
| Posts and comments we remove | The photo goes at once, the rest within 30 days | — |
| A suspended account | Hidden from everyone, and kept until you delete it or ask us to | Delete my feed account, or email us |
| Photos uploaded but never posted | About a day | — |
| Early access email | One year at most | Remove my email, on the early access page |

Deleting takes effect at once in the server's database. A photo can stay in Cloudflare's cache for up to 10 more minutes. Devices that already loaded something may still show it for a while. Answers kept so that a repeated request isn't posted twice last 24 hours. Cloudflare also keeps restore points of the database, for up to 30 days, in case something breaks; we don't use them to bring back what you deleted.

A feed account belongs to the device that made it and the devices you link to it. If you delete the app from all of them first, nothing can prove that the account is yours, so please delete the account in the app before you remove it. If it's too late for that, email us your display name and the posts, and we will remove them.

## 5. The web app's cookie and storage

The web app sets one cookie of its own. It holds the browser's feed key, lasts up to 400 days, and can't be read by scripts on the page. It is set the first time the page asks our server for something: the feed, the weather or a live lookup. Your flights, settings and keys are in the browser's storage for this site. There are no advertising or analytics cookies, and no other company's scripts.

## 6. Who gets data

We don't sell your data, share it for advertising, or use it to track you across apps or websites. Besides what you make public or share yourself, data goes only to:

- Cloudflare, which hosts the server and the web app;
- Oracle Cloud, if the optional helper is running (section 3);
- the companies that carry and keep our email, if you write to us;
- AeroDataBox, which gets the flights and airports our server looks up, without who asked;
- the services in section 2, which get only the request described there;
- authorities, when the law requires it.

These hosting and email companies work for us and may use what they hold only for that, with protection equal to this policy. They have computers in many countries, so your data may be handled outside your own.

Where the law asks for a reason to use data: we run the feed, friends, sync and live pages because you asked for them; we keep counters and review reports because we have a legitimate interest in keeping the service safe; and we use your location, camera and calendar, and your email on the early access list, with your consent, which you can take back at any time.

## 7. Children

Keepsky is not made for children under 13, and nobody under 13 may use the flight feed or friends. If your country sets a higher age for this, that age counts. If you believe a child has an account, email us and we will delete it.

## 8. Your rights

Depending on where you live (for example under the GDPR, California law or India's data protection law) you may have the right to see, correct, move or delete your data, or to object to how it is used. Most of it is on your device and in your hands. You can export your flights as a file in the iPhone and iPad app. For anything on our server, use the delete options above or email us. We answer within 30 days. We may ask for something that shows the account is yours. You can also complain to your local data protection authority.

## 9. Security

Connections use HTTPS. Synced data and live pages are encrypted on your device with keys the server doesn't have. Flights found in forwarded emails are encrypted by the server, right after it reads them, so that only your devices can open them. Feed posts, profiles and comments aren't encrypted this way, because they are meant to be seen. No system is perfectly safe; if we learn of a breach that affects you, we will say so here and in the app's release notes, and tell the authorities where the law asks for it.

## 10. Changes

If this policy changes, we update the date at the top. We mention significant changes in the app's release notes.

## Contact

Mahak Fahad
[keepsky@mahakf.xyz](mailto:keepsky@mahakf.xyz)
