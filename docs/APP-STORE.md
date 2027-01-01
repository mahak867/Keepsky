# Releasing Keepsky on the App Store

Everything for the first public release, written for building without owning a Mac. Section 1 is the owner's list; the rest is what each step needs, ready to paste.

Checked against Apple's pages on January 1, 2027 (App Review Guidelines of October 16, 2026). Nobody can promise an approval. Apple's rules change: the pages are linked at the end, so look again on the day you submit.

**What 1.0 is:** the iPhone and iPad app. Free, no purchases, no Premium, no live planes. The Mac app, the Apple Watch app and Apple Wallet passes are left for later (section 10).

## 1. What only the owner can do

In this order. Nobody else can do these, and no workflow does them.

1. **Join the Apple Developer Program.** 99 USD a year, at developer.apple.com/programs/enroll, from a browser or the Apple Developer app (section 2).
2. **Reserve the name.** App Store Connect › Apps › + › New App: platform iOS, name Keepsky, your bundle ID, SKU `keepsky-ios`. The form says at once if the name is taken (section 5).
3. **Make the API key.** App Store Connect › Users and Access › Integrations › Team Keys, role Admin; download the `.p8` once and save it as a GitHub secret with its two IDs (section 4).
4. **Buy the flight-data plan and switch lookups on.** AeroDataBox, from $7.50 a month; the steps are in [backend/README.md](../backend/README.md), "Flight lookups". Ask AeroDataBox in writing whether one plan may serve all users, and keep the reply. Do this before you submit: without it Apple sees an app that can't look anything up. The live planes need nothing: this version is built without them, and they come back in an update once adsb.fi and OpenSky say yes in writing ([DATA-SOURCES.md](DATA-SOURCES.md)).
5. **Put the pages online.** The website's build turns [PRIVACY.md](PRIVACY.md) and [SUPPORT.md](SUPPORT.md) into keepsky.mahakf.xyz/privacy and /support. Read them, say yes, open both on a phone, and send a test mail to keepsky@mahakf.xyz.
6. **Try the app on a real iPhone.** This has never been done. Run the release workflow, install the build through TestFlight and go through the list in section 5.
7. **Fill in App Store Connect and press Submit.** Paste section 6, upload the pictures from section 7, answer the EU trader question, choose "Manually release this version".
8. **Look at the reports every day.** From the day the feed is open, read the moderation queue daily, act within 24 hours and answer the mail. If nobody can for a while, switch the feed off.

## Before you submit: the checklist

**Must be true, or the app is likely to be sent back**

- [x] **(code) A server from the first start.** A new install uses `AppLinks.publicServer` (`https://keepsky.mahakf.xyz`) for the feed, friends, comparing and live pages. Sync stays off until someone turns it on.
- [x] **(code) The app is let through on that address.** `web/worker/index.ts` accepts `/v1/` requests that carry the device's own key and nothing a browser adds. Once it is online, test a post, a report and a live page from a real iPhone.
- [x] **(code) Nobody pastes in a key (3.1.1).** Flights are looked up through Keepsky's server with one plan of its own, with a limit per person and a cap per month. The key boxes, the links to key shops and the FAA notices that needed a key are gone.
- [ ] **Lookups are switched on** (section 1, point 4), and a real flight works in the build you submit. Look at the plan's use once a week.
- [x] **(code) Nothing is made up (2.1, 2.2, 2.3.1).** When a flight can't be looked up, the app says why and shows the times someone enters (`EnteredTimesProvider`). Only the demo trip, which a person adds themselves, is made up, and it says Demo.
- [x] **(code) No live planes in this version (5.2.2, 2.5.19).** The release workflow builds with `KEEPSKY_STORE`: no Sky page, no adsb.fi, OpenSky, adsb.lol or adsbdb, and Airports stands in the dock instead. It is decided when the app is built, not by a switch, and the workflow stops if the build still has them.
- [x] **(code) No owners' names (5.1.1(viii)) and no aircraft photos without a licence (5.2.1).**
- [x] **(code) No word about Premium.** `PLAN_MODE` must stay unset on the server while Apple reviews. Never switch Premium on from the server later: it comes in an app update with Apple's own in-app purchase.
- [ ] **Policy and support pages online**, and the same addresses in App Store Connect. The app links to `https://keepsky.mahakf.xyz/privacy` and `https://keepsky.mahakf.xyz/support`.
- [x] **(code) The policy inside the app matches PRIVACY.md** (`Keepsky/Views/PrivacyPolicyView.swift`). Change both together.
- [x] **(code) Contacts and Device ID in `Keepsky/PrivacyInfo.xcprivacy`** (section 6, App Privacy).
- [x] **(code) The location question says who gets the position**, as guideline 5.1.2(i) asks: only Apple Maps, in this version (`tools/store_edition.py`).
- [ ] **The server is ready:** `FEED_SECRET` and `MOD_TOKEN` are set, every migration in `backend/migrations` is applied, and you can open the moderation queue. D1's free plan holds roughly 1,500 feed photos; bind an R2 bucket if you expect more.
- [ ] **Built with a current SDK.** Since April 28, 2026 uploads must use Xcode 26 or later. The workflow picks the newest released Xcode on the runner.

**Should be done**

- [x] Public holidays come from the service's new version; the old one ends on January 31, 2027.
- [ ] **An age check for the feed and friends** (section 11): the law in California from January 1, 2027, and in Texas since June 2026. Not one of Apple's review rules.
- [ ] Look at photos before others see them. The word filter reads text only, in English, Hindi and Tamil. Apple's on-device SensitiveContentAnalysis can check a photo before it is posted.
- [ ] Ask for a 30-minute video appointment with App Review (developer.apple.com/distribute/app-review) before submitting, about the individual account.
- [ ] Pricing and Availability: untick mainland China, where Flightradar24 was taken off the store over flight data in 2021.
- [ ] Store pictures: take them again, now that the sample flights use codes no airline holds (XX, YY, ZZ, X0).

**Already in the app** (checked in the code): delete the feed account in the app; report and block on posts, comments and people; a word filter; hiding after 3 reports; rules people agree to before the first post, comment or name; a privacy policy and contact in Settings and in the feed's menu; no airline logos; no ads, analytics, tracking or purchases; a privacy manifest in every target; a usage text for every permission.

## 2. Apple Developer Program

- Enrol as an individual at developer.apple.com/programs/enroll: **99 USD a year** (or the local price). You need an Apple ID with two-factor authentication and must be of legal age where you live. Your legal name shows on the App Store as the seller.
- **Fee waivers** are only for nonprofits, accredited educational institutions and government bodies, not individuals or students enrolling for themselves. Check the current fee-waiver page; if your university enrols as an organisation, it could publish under its name instead.
- Enrolment can be done from Windows in a browser or the Apple Developer app on your iPhone.

## 3. Bundle ID, App Group and signing

1. Pick a `BUNDLE_PREFIX`: a reverse domain you own (for example `com.yourname`). It can't be changed once a build is uploaded. Note your 10-character Team ID (Membership page on developer.apple.com). The release workflow takes both as settings (section 4), so `Config/Base.xcconfig` can stay as it is; on a Mac of your own, set `BUNDLE_PREFIX` and `DEVELOPMENT_TEAM` there.
2. That gives these IDs. Register them in Certificates, Identifiers & Profiles (works in a browser):

   | Target | Bundle ID |
   | --- | --- |
   | iPhone/iPad app | `<prefix>.keepsky` |
   | Widgets | `<prefix>.keepsky.widgets` |
   | Watch app (optional) | `<prefix>.keepsky.watchkitapp` |
   | Watch complications (optional) | `<prefix>.keepsky.watchkitapp.widgets` |

   Turn on **App Groups** for each and create the group `group.<prefix>.keepsky`. Turn on **Time Sensitive Notifications** for the app.
3. Generate the project for a paid account (no `--free-apple-id`): `python3 tools/gen_xcodeproj.py`, or `python3 tools/gen_xcodeproj.py --with-watch` to ship the watch app. This uses `Config/Keepsky.entitlements` (App Group plus Time Sensitive).
4. Version and build: `MARKETING_VERSION` (1.0) and `CURRENT_PROJECT_VERSION` (1) live in `tools/gen_xcodeproj.py` and `project.yml`. Every upload needs a higher build number; the release workflow sets one from its run number, so there is nothing to edit.
5. **Mac and Vision Pro.** The iPhone app is set to run on Apple silicon Macs and Vision Pro ("Designed for iPad"), so App Store Connect offers it there automatically. Untick both in Pricing and Availability for 1.0: neither has been tried. The native Mac app (`--with-mac`) has its own bundle ID, so it would need its own App Store listing; leave it for later.

## 4. Building and uploading without a Mac

The workflow [ios-release.yml](../.github/workflows/ios-release.yml) builds the app on a GitHub Mac, signs it and uploads it to App Store Connect. It is started by hand, runs from main only, stops in its first step if something is missing, and never submits for review. **It has never been run**: that needs the paid account.

1. **The key.** App Store Connect › Users and Access › Integrations › App Store Connect API › **Team Keys** › +, role **Admin**. Signing for the App Store without a Mac needs that role, according to developers on Apple's forum. The `.p8` can be downloaded once. Whoever has it can act on your whole developer account: keep it out of the repository, mail and chats, and revoke it on the same page if it ever leaks.
2. **Where it goes.** GitHub › Settings › Environments › New environment, named `app-store`. Under Deployment branches and tags choose Selected branches and add `main`, so that no other branch can read the secrets. Add there:

   | Name | Kind | Value |
   | --- | --- | --- |
   | `ASC_KEY_ID` | Secret | The key's ID |
   | `ASC_ISSUER_ID` | Secret | The Issuer ID above the list of keys |
   | `ASC_KEY_P8` | Secret | The `.p8` file, base64-encoded (its text as it is works too) |
   | `APPLE_TEAM_ID` | Variable | The 10-character Team ID |
   | `BUNDLE_PREFIX` | Variable | The prefix from section 3 |

   On Windows, this copies the file base64-encoded: `[Convert]::ToBase64String([IO.File]::ReadAllBytes("AuthKey_XXXX.p8")) | Set-Clipboard`
3. **Before the first run,** do section 3 (IDs and App Group), create the app record (section 5), and add your iPhone under Certificates, Identifiers & Profiles › Devices. The archive is first signed for development, and Apple can refuse to make that profile for a team with no device.
4. **Run it.** Actions › ios-release › Run workflow › main. Leave the version empty for 1.0. The build appears in App Store Connect › TestFlight after Apple has processed it.
5. **If signing fails:** "no devices" means step 3. "Cloud signing permission error" means the key isn't Admin. A message about too many certificates means that old "Created via API" development certificates have to be revoked, since each run may make one.

**On a borrowed Mac instead:** sign in to Xcode with the paid account, set the two values in `Config/Base.xcconfig`, run `python3 tools/gen_xcodeproj.py`, then Product › Archive › Distribute App › App Store Connect. In Organizer, right-click the archive › Generate Privacy Report to see the privacy manifests put together.

## 5. App record and TestFlight

- **The app record** has to exist before the first upload: App Store Connect › Apps › + › New App. If Keepsky is taken, use `Keepsky: Flight Logbook` (23 characters).
- **Internal testing:** you and up to 100 people on your team, with no review. A build works for 90 days.
- **External testing:** up to 10,000 people by email or public link. The first build of a version gets a short review.

**On a real iPhone, for the first time.** So far the app has run only in simulators, with demo data. Go through all of it:

- [ ] A clean install: the welcome, "Try a demo trip", and removing it in one tap
- [ ] Every place in the dock: Feed, Flights, Airports, Passport, and + (post a photo); Friends from the feed; black, light and automatic
- [ ] A real flight, looked up and followed for a day, with its alerts arriving while the app is closed; and one typed in from the ticket
- [ ] Scanning a real boarding pass, on paper and from a screenshot; import from the calendar and from a confirmation email
- [ ] The Lock Screen, Dynamic Island, Home Screen widgets, StandBy, Control Center
- [ ] Every permission refused, one by one: location (When to leave), camera, calendar, notifications, Photos
- [ ] The same on an iPad: Apple reviews on both, and the app runs there
- [ ] While the server is busy or away: the feed says so and nothing is lost
- [ ] The plane in 3D and the keepsake pass: how smooth they are, how warm the phone gets, sharing the pass, saving a print to Photos
- [ ] The feed with two accounts: post, comment, report, block, delete a post, delete the account
- [ ] Friends with two phones: connect, compare, stop comparing
- [ ] A live page opened on another phone, then stopped; sync with a second device
- [ ] No connection, Low Power Mode, large text, VoiceOver, Reduce Motion, and another language
- [ ] Privacy policy, Support website and Contact the developer all open

## 6. App Store Connect fields

### App information

| Field | Value |
| --- | --- |
| Name (30) | Keepsky |
| Subtitle (30) | Flight logbook and keepsakes |
| Primary category | Travel |
| Secondary category | Navigation |
| Privacy policy URL | https://keepsky.mahakf.xyz/privacy |
| Support URL | https://keepsky.mahakf.xyz/support |
| Marketing URL (optional) | https://keepsky.mahakf.xyz/early-access |
| Price | Free |
| Copyright | 2027 Mahak Fahad |
| Content rights | Yes, it shows third-party content, and you have the rights to it (true for this version, once the point about real flights is settled) |
| EU trader status | Your own answer (Digital Services Act). Traders' address, phone and email are shown on the store page. Apple's page lists what decides it |

### Promotional text (170)

<!-- store:promo -->
> Keep a pass from every flight, see the plane you flew on in 3D, and watch your passport fill up. Look around first with a made-up trip. No ads and no tracking.

This one can be changed at any time without a new review.

### Keywords (100 bytes, no spaces after commas)

<!-- store:keywords -->
```
plane,airport,gate,delay,boarding,arrivals,departures,airline,travel,trip,layover,widget,passport
```

The name and subtitle are searched already, so their words aren't repeated. No names of airlines or other apps: guideline 2.3.7 forbids it.

### Description (4000)

<!-- store:description -->
> Keepsky keeps every flight you take. Each one becomes a pass you can turn in your hand, a plane in 3D, a line on your globe and a page in your passport. Add a flight by its number, by scanning your boarding pass, from your calendar, from a confirmation email or by hand.
>
> KEEP IT
> • A keepsake pass for each flight, stamped when you land. A souvenir, not a boarding pass
> • Your window: open a flight and the view outside matches the time of day on your route
> • The plane you flew on in 3D. Turn it around and look at it from any side
> • Passport: distance, hours, airports, countries and planes, with a year in review
> • Bring your history from a spreadsheet or another logbook, and take it out again at any time
>
> KNOW WHAT YOU MAY BE OWED
> • What the airline may owe you after a long delay or a cancellation, under Indian, EU, UK and US rules
>
> ON THE DAY
> • Look your flight up by its number for its times, gate and delays, with where each fact came from and how old it is
> • A countdown to check-in, boarding, takeoff and landing, in each airport's own time
> • When to leave for the airport, with the traffic now
> • A connection check: how long you have, and the walk from gate to gate
> • Which side of the plane gets the sun, and when it rises or sets
> • Airport weather in plain words
> • Your next flight on the Lock Screen, in the Dynamic Island, in widgets and in Control Center
>
> SHARE IT, IF YOU LIKE
> • A live page for one flight that family can open in any browser. It ends by itself after landing
> • A feed for photos from your flights, with likes and comments
> • Friends: connect with a link or a code
>
> YOURS
> • No ads and no tracking. The feed needs a name you pick, no email and no password. The rest needs no account
> • Your flights stay on your device. If you sync them, they are encrypted before they leave it
> • Black by default, with a light look in Settings
>
> For iPhone and iPad. In English, Spanish, French, German, Japanese, Hindi and Simplified Chinese.
>
> Keepsky sells no tickets and isn't connected to any airline or airport. Flight data comes from AeroDataBox, can be late or missing for some flights, and the number of lookups a month is limited. On the day, go by what the airline and airport tell you.

The first lines and pictures say what only Keepsky does, because guideline 4.3(b) turns away apps that look like what is already there; a flight tracker was sent back twice for it in September 2026.

**Add this only in the update that brings live planes back** (after "ON THE DAY"):

<!-- store:optional -->
> THE SKY ABOVE YOU
> • Point your phone up and see which planes are over you, how high they are and which way they are going
> • Watch your own plane on a satellite Earth, with the path it has flown
> • Positions come from volunteers' receivers, so some planes and some places are missing

Leave out: Premium and prices, comparing with friends while it may become part of Premium, live planes, names of other apps, the Apple Watch app and the Mac app (not in this build), Wallet passes (switched off), other phone systems (guideline 2.3.10), and any count of users, planes or airports.

**What's New:** not asked for on a first version.

### Age rating

Apple works out the rating from these answers. With them it should be **13+** in most countries, because a social feed alone gives 13+; Apple's table gives A16 in Brazil, 15+ in Korea and 16+ in Vietnam.

| Question | Answer | Why |
| --- | --- | --- |
| Parental Controls | No | |
| Age Assurance | No | The app doesn't check ages |
| Unrestricted Web Access | No | Links open in Safari; there is no browser inside |
| User-Generated Content | **Yes** | The feed |
| Social Media | **Yes** | A feed with likes, comments and follows |
| Social Media Disabled for Users Under 13 | No | That needs Apple's Declared Age Range API |
| Messaging and Chat | **Yes** | Comments count: Apple's text includes public posting |
| Shared Location | No | A live page shows a plane, not a person's position. If you would rather say Yes, the rating stays the same |
| Advertising | No | |
| Dating and Relationships (new, asked from January 12, 2027) | No | Friends are people you already know. There is no matching |
| Profanity, horror, alcohol, tobacco, drugs | None | |
| Medical information, health topics | None | |
| Sexual content, nudity | None | |
| Violence, weapons | None | |
| Gambling, simulated gambling, contests, loot boxes | None / No | |
| Made for Kids | No | |

### App Privacy

Answer **Yes, we collect data from this app**. This must match PRIVACY.md and `Keepsky/PrivacyInfo.xcprivacy`. "Collect" means sent off the device and kept longer than it takes to answer. For every line: used for tracking **No**, purpose **App Functionality** only.

| Data type | What it is here | Linked to the person | In `Keepsky/PrivacyInfo.xcprivacy` |
| --- | --- | --- | --- |
| Identifiers › User ID | Feed display name and account number | Yes | Yes |
| Identifiers › Device ID | Counters per IP address and device key, against abuse and for a fair share of lookups: about 2 days, a month for lookups | No | Yes |
| Location › Precise Location | Where a photo was taken, to about 10 metres, only if the person switches it on for that photo | Yes | Yes |
| Contacts | Who you follow, block and are friends with. Apple's definition includes a "social graph". The address book is never read | Yes | Yes |
| User Content › Photos or Videos | Feed photos, profile picture | Yes | Yes |
| User Content › Other User Content | Captions, comments, likes, bio, reports | Yes | Yes |
| Other Data › Other Data Types | Flight tags, home airport, totals for comparing, watched flights, linked devices' names | Yes | Yes |

**Not collected, and why:**

- *Where the person is.* Used on the device and by Apple Maps to work out when to leave. It never goes to our server. This version has no sky view, which would send it to adsb.fi.
- *Flights someone looks up.* The server keeps the answers up to 7 days for others who ask the same, with nothing that says who asked. Apple's definition is about data of a person; if you would rather be on the safe side, declare Search History, App Functionality, not linked, in both places.
- *Synced flights, live pages and email import results.* Encrypted so that the server can't read them.
- *Email address.* The app never asks for one. The early access list is on the web page only.
- *Health, financial, browsing, search history, usage data, diagnostics.* Not sent.

The manifests of the widgets, the Mac app and the watch app declare no collected data. That holds: they send nothing that is kept (the Mac app reads the synced copy).

### Export compliance

`Config/Keepsky-Info.plist` already sets `ITSAppUsesNonExemptEncryption` to `NO`, so App Store Connect won't ask. That is accurate as long as Keepsky uses only encryption built into Apple's operating system: HTTPS through URLSession, and CryptoKit (AES-GCM, X25519, HKDF) for sync, email import and live pages. It bundles no encryption library of its own and no proprietary algorithm. If App Store Connect asks anyway, the matching answer is that the app uses only the encryption in Apple's operating system. Apple's page notes some apps using exempt encryption may still owe the US government a year-end self-classification report; check the linked BIS page once.

### App Review information

- Sign-in required: **No**.
- Contact: your name, email, and phone with its country code (`+`).
- Notes (up to 4000 bytes):

<!-- store:notes -->
> Keepsky is a flight logbook that turns each flight into a keepsake: a pass, the plane in 3D, a window view and a passport. No account is needed to review it.
>
> WHAT IT IS NOT. Keepsky sells no tickets and provides no air travel service. It shows travellers information about their own flights and isn't for navigation.
>
> BUSINESS MODEL. Free. No purchases, ads, subscriptions, analytics or tracking in this version. It is the same in every country.
>
> START HERE. On the welcome screen tap Continue, then "Try a demo trip" under "Just looking?". It adds a sample trip, marked Demo, that follows the real clock: one flight in the air, one boarding with a tight connection, one delayed, one cancelled, some past ones. The banner in Flights removes it in one tap.
> - Flights (dock): open the flight in the air for its window, times, connection, airport weather, the plane in 3D (aircraft card) and the keepsake pass.
> - The cancelled flight shows "Your rights".
> - Passport (dock): totals, year in review, prints.
> - Airports (dock): weather, map and guide.
>
> ADD A REAL FLIGHT. Search button > type a number and pick the day. Schedules, gates and delays come from AeroDataBox through our own server, under our paid plan; each person has a fair share a month. If a flight isn't found, the times can be typed in from the ticket. The app never makes up times for a real flight.
>
> FEED (user content). Tap Feed in the dock. Reading needs no account. The first post, comment or name shows the rules with I agree; then pick a name. No email or password: the account is a random key in this device's Keychain.
> - Report and Block: the ... menu on a post, touch and hold on a comment, the ... menu on a profile.
> - Delete the account and all its content: the person icon in the feed > Delete my feed account.
> - Rules, privacy policy and contact are in the same menu.
> - Offensive words are masked, slurs and web links refused. What three people report is hidden until we look. We read reports every day and remove bad content and ban the account within 24 hours. A banned account can't post, comment, or link a new device, and new accounts are limited per network.
>
> FRIENDS. Open Friends from the feed. It takes two devices; the attached video shows it.
>
> PERMISSIONS are asked for only when used: camera (boarding pass), location (When to leave), calendar, notifications, add to Photos. Everything else works if they are refused.
>
> OTHER SERVICES: AeroDataBox (flight data, our plan); Apple Maps; Open-Meteo, aviationweather.gov and the FAA (weather, US delays); OpenStreetMap (airport places); Nager.Date (holidays). Airlines appear as two-letter tiles, with no logos.
>
> Tested on: [iPhone model, iPad model, iOS version]. Contact: keepsky@mahakf.xyz

Attach a short video of two devices connecting in Friends, and fill in what you tested on. Apple sends incomplete submissions back. In the update that brings live planes back, name adsb.fi and OpenSky and attach their written permission.

Check each path in these notes on the build you submit. They were written from the code, not by tapping through the app.

## 7. Screenshots

Apple changed the sizes. Its page now asks for the **medium** iPhone size, and for iPad 13-inch because the app runs on iPad. Up to 10 pictures per size, PNG or JPEG, no transparency.

| Set | Size | Needed | How |
| --- | --- | --- | --- |
| iPhone, medium Dynamic Island (iPhone 17 Pro) | 1206 × 2622 | **Yes** | `ios-tests` with `store_sizes` **off** |
| iPhone, large Dynamic Island (iPhone 17 Pro Max) | 1320 × 2868 | Yes in practice: without it Apple asks for the older 6.5-inch size | `ios-tests` with `store_sizes` **on** (1290 × 2796 if the runner has only a 15 Pro Max) |
| iPad 13-inch | 2064 × 2752 | **Yes** | The same run, `^ipad-` |

The two iPhone sets are the same pictures from two runs: Actions › ios-tests › Run workflow, `screens_only` on, `store_edition` **on** (the version without live planes), and this in `shots`:

```
^(black-0[1246]|look-0[1469]|store-|edition-|ipad-)
```

The run's own log still says that App Store Connect refuses 1206 × 2622. That was true before; Apple's page lists it now.

**Order, and the line above each picture if you add one:**

| | Shot in `tools/screenshots.sh` | Shows | Line |
| --- | --- | --- | --- |
| 1 | `look-04-pass-in-the-air` | The keepsake pass | Keep a pass from every flight |
| 2 | `look-06-plane-dark` | The plane in 3D | The plane you flew on |
| 3 | `black-04-passport` | Totals and globe | Every flight adds up |
| 4 | `store-rights` | A long delay | Know what you may be owed |
| 5 | `black-06-flight` | A flight in the air, black look | Your window, your flight |
| 6 | `store-connection` | The connection check | Will you make it? |
| 7 | `look-09-window-side-dark` | Sun and window side | Which side gets the sunset? |
| 8 | `black-01-feed` | The feed, with the dock | Photos from the window |
| Spare | `black-02-flights`, `01-my-flights` | The list of flights | |
| Not in 1.0 | `black-03-sky`, `sky-10-glass`, `friends-02-compare` | Live planes, comparing | |

Before you upload: the demo flights must be marked as they are in the app, no real airline's name or code may show, every photo in the sample feed must be yours to use, and the picture has to match the build you submit.

**iPad.** With `store_sizes` on, the `ipad-` shots use the 13-inch iPad. Run with `^ipad-`. Use `ipad-01-flights-portrait-dark`, `ipad-07-rights-portrait-dark`, `ipad-05-connection-landscape-dark` and `ipad-08-passport-landscape-dark`. Check them by eye.

## 8. On the day

- [ ] The checklist at the top is done, and the build came from main.
- [ ] The build number is higher than the last upload (the workflow sees to it).
- [ ] App Privacy, PRIVACY.md, the policy in the app and the manifests say the same.
- [ ] A fresh install with no key: the demo trip works, and the feed opens.
- [ ] The privacy and support pages open from the store page's links.
- [ ] Release: "Manually release this version".
- [ ] Someone reads the moderation queue and the mail while Apple reviews, and every day after.

## 9. Community rules

The app's own words are in `FeedAgreement.rules` (`Keepsky/Services/FeedAgreement.swift`); the support page has the same rules. If they change, raise `FeedAgreement.rulesVersion`, so that everyone agrees again.

> **Flight feed rules.** Post your own photos from your own flights. No hate, harassment, threats, nudity, violence or spam, and no other people's personal details, boarding passes or booking codes. There is zero tolerance for objectionable content and abusive users: posts and comments that break these rules are removed, and the accounts that post them are banned, usually within 24 hours of a report. Report a post from its ••• menu, or a comment by touching and holding it, and block anyone you don't want to see. Nobody under 13 may use the feed. Contact: keepsky@mahakf.xyz.

## 10. Later versions

- **Mac.** The Mac app ([MAC.md](MAC.md)) has its own bundle ID, so it needs its own App Store record, 16:10 pictures (for example 2880 × 1800) and a trial on a real Mac. It shows AeroDataBox data with no credit yet.
- **Apple Watch.** Tick `with_watch` in the release workflow, register the two watch IDs, and add watch pictures (for example 416 × 496).
- **Wallet passes.** Need a pass certificate from the paid account ([WALLET.md](WALLET.md)).
- **Premium.** Apple's own in-app purchase, commercial licences for the data, and a new privacy policy, label and review notes.

## 11. The age check: what it would take

California's law has applied since January 1, 2027, and Texas's since June 4, 2026: an app has to ask the phone for an age signal at the first start, and then counts as knowing the person's age range. This is a legal duty, and Apple says that it doesn't change App Review. This is not legal advice.

- **What changes for people.** Apple's own sheet asks whether to share an age range with Keepsky (under 13, 13 to 17, 18 and over), never a birthday. Under 13: the feed and friends are off and say why, and the logbook works as before. Nobody is asked twice on the same device. If someone declines, the rule stays as it is today: the feed's rules say that nobody under 13 may use it.
- **In the app.** Apple's Declared Age Range framework (iOS 26 and later), asked once before the first look at the feed in places where the law applies, and its answer kept on the device. The gate sits where the rules sheet is today (`FeedAgreement`), so posting, commenting, names and friends are all behind it. About two days of work with tests and seven languages.
- **From the owner.** The paid developer account: the framework needs a capability that is switched on there, so it can't be tried on a real phone before. Then one yes, because the policy gets a new sentence about age ranges.
- **India, from May 2027.** Under 18 counts as a child there and needs a parent's verifiable consent. The simplest answer is a feed for 18 and over in India.

## Sources

- App Review Guidelines (1.2, 2.1, 2.3, 5.1.1, 5.1.2, 5.2.2): https://developer.apple.com/app-store/review/guidelines/
- App privacy details (what "collect" means, data types): https://developer.apple.com/app-store/app-privacy-details/
- Name, subtitle, bundle ID: https://developer.apple.com/help/app-store-connect/reference/app-information/app-information
- Promotional text, description, keywords, review notes: https://developer.apple.com/help/app-store-connect/reference/app-information/platform-version-information/
- Screenshot sizes: https://developer.apple.com/help/app-store-connect/reference/app-information/screenshot-specifications/
- Age ratings: https://developer.apple.com/help/app-store-connect/reference/app-information/age-ratings-values-and-definitions/
- Current upload requirements (SDK): https://developer.apple.com/news/upcoming-requirements/?id=04282026a
- EU trader status: https://developer.apple.com/help/app-store-connect/manage-compliance-information/manage-european-union-digital-services-act-trader-requirements/
- Required reason APIs and privacy manifests: https://developer.apple.com/documentation/bundleresources/describing-use-of-required-reason-api
- Encryption export rules: https://developer.apple.com/documentation/security/complying-with-encryption-export-regulations
- Fee waivers: https://developer.apple.com/help/account/membership/fee-waivers/
- App Store Connect API keys: https://developer.apple.com/documentation/appstoreconnectapi/creating-api-keys-for-app-store-connect-api
- Signing with an API key needs Admin (developers' reports, not a statement by Apple): https://developer.apple.com/forums/thread/698117
