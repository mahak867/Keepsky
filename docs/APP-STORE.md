# Releasing Keepsky on the App Store

Everything for the first public release, written for building without owning a Mac. Section 1 is the owner's list; the rest is what each step needs, ready to paste.

Checked against Apple's pages on December 31, 2026. Apple's rules change: the pages are linked at the end, so look again on the day you submit.

**What 1.0 is:** the iPhone and iPad app. Free, no purchases, Premium off. The Mac app, the Apple Watch app and Apple Wallet passes are left for later (section 10).

## 1. What only the owner can do

In this order. Nobody else can do these, and no workflow does them.

1. **Join the Apple Developer Program.** 99 USD a year, at developer.apple.com/programs/enroll, from a browser or the Apple Developer app (section 2).
2. **Reserve the name.** App Store Connect › Apps › + › New App: platform iOS, name Keepsky, your bundle ID, SKU `keepsky-ios`. The form says at once if the name is taken (section 5).
3. **Make the API key.** App Store Connect › Users and Access › Integrations › Team Keys, role Admin; download the `.p8` once and save it as a GitHub secret with its two IDs (section 4).
4. **Settle the data permissions.** Get a written yes from adsb.fi and OpenSky for a public App Store app, or have both switched off by default before the upload ([DATA-SOURCES.md](DATA-SOURCES.md)).
5. **Put the pages online.** Publish [PRIVACY.md](PRIVACY.md) and [SUPPORT.md](SUPPORT.md) at the two addresses in `Keepsky/App/AppLinks.swift`, open both on a phone, and send a test mail to keepsky@mahakf.xyz.
6. **Try the app on a real iPhone.** This has never been done. Run the release workflow, install the build through TestFlight and go through the list in section 5.
7. **Fill in App Store Connect and press Submit.** Paste section 6, upload the pictures from section 7, answer the EU trader question, choose "Manually release this version".
8. **Look at the reports every day.** From the day the feed is open, read the moderation queue daily, act within 24 hours and answer the mail. If nobody can for a while, switch the feed off.

## Before you submit: the checklist

**Must be true, or the app is likely to be sent back**

- [ ] **(code) A server from the first start.** Without an address in the app, the feed, friends, comparing and live pages only say that they need a server, and a reviewer can't see them. The branch `feature/ios-store-ready` sets `AppLinks.publicServer` to `https://keepsky.mahakf.xyz`; the store words and the review notes below assume that it is in.
- [ ] **(code) Let the app through on that address.** `web/worker/index.ts` answers 403 to every request that changes something and has no browser `Origin` header, and the app sends none. Reading the feed works, but making an account, posting, reporting, blocking, friends and live pages don't. Fix the worker, or point the app at the backend's own address, then test a post and a report from the app.
- [ ] **Live planes: permission or off (guideline 5.2.2).** Apple asks that an app is "specifically permitted" to use a service, and may ask for proof. adsb.fi's open data is for personal, non-commercial use, and OpenSky wants a written licence for a live product. Both are on by default today. Until this is settled, the Sky page, the live dot on the map, "What's that plane?" and the recorded track have no source that a public app may use. If the answer is no, switch both off by default, and hide the Sky page or say on it plainly that live planes are off. Leave the optional paragraph (section 6) and the sky pictures out.
- [ ] **Real flights need the person's own AeroDataBox key.** Without one the app shows made-up flights marked Demo. The store text says so near the top. A reviewer may still ask why the main feature needs a key from somewhere else, so make sure that the demo trip shows everything.
- [ ] **Policy and support pages online**, and the same addresses in App Store Connect. The app links to `https://mahakf.xyz/keepsky/privacy` and `https://mahakf.xyz/keepsky/support`.
- [ ] **(code) The policy inside the app matches PRIVACY.md.** `Keepsky/Views/PrivacyPolicyView.swift` still says that email import results are encrypted on your device (the server encrypts them) and, before `feature/ios-store-ready`, that nothing goes to a server until you enter its address. It doesn't mention comparing totals, friend invites, the profile's bio and home airport, the routes sent for "Your routes", calendar addresses, or the sites that host aircraft photos.
- [ ] **(code) Two more entries in `Keepsky/PrivacyInfo.xcprivacy`:** Contacts and Device ID (section 6, App Privacy).
- [ ] **(code) The location question names who gets it.** Guideline 5.1.2(i) wants people told where their data goes. `NSLocationWhenInUseUsageDescription` doesn't say that the sky view sends the position to adsb.fi.
- [ ] **The server is ready:** `FEED_SECRET` and `MOD_TOKEN` are set, every migration in `backend/migrations` is applied, and you can open the moderation queue. D1's free plan holds roughly 1,500 feed photos; bind an R2 bucket if you expect more.
- [ ] **Built with a current SDK.** Since April 28, 2026 uploads must use Xcode 26 or later. The workflow picks the newest released Xcode on the runner.

**Should be done**

- [ ] Public holidays come from an API version whose maker ends it on January 31, 2027 (DATA-SOURCES.md, Nager.Date).
- [ ] Aircraft photos: find out each photo's licence, or hide them (DATA-SOURCES.md).
- [ ] Sample flights: the codes VL, HY and CB may belong to real airlines. `feature/ios-store-ready` replaces them; take the store pictures after that.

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
- [ ] Every place in the dock: Feed, Flights, Sky, Passport, and + (post a photo); Friends from the feed; black, light and automatic
- [ ] A real flight with an AeroDataBox key, followed for a day, with its alerts arriving while the app is closed
- [ ] Scanning a real boarding pass, on paper and from a screenshot; import from the calendar and from a confirmation email
- [ ] The Lock Screen, Dynamic Island, Home Screen widgets, StandBy, Control Center
- [ ] Sky: the location question, the compass, the camera view, and what it shows when you say no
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
| Subtitle (30) | Flight tracker and logbook |
| Primary category | Travel |
| Secondary category | Navigation |
| Privacy policy URL | https://mahakf.xyz/keepsky/privacy |
| Support URL | https://mahakf.xyz/keepsky/support |
| Marketing URL (optional) | https://keepsky.mahakf.xyz/early-access |
| Price | Free |
| Copyright | 2026 Mahak Fahad |
| Content rights | Yes, it shows third-party content, and you have the rights to it (true only once the data permissions are settled) |
| EU trader status | Your own answer (Digital Services Act). Traders' address, phone and email are shown on the store page. Apple's page lists what decides it |

### Promotional text (170)

<!-- store:promo -->
> Follow a flight from gate to gate, keep a pass from every trip, and see how far you've flown. Look around first with a made-up trip. No ads and no tracking.

This one can be changed at any time without a new review.

### Keywords (100 bytes, no spaces after commas)

<!-- store:keywords -->
```
plane,airport,gate,delay,boarding,arrivals,departures,airline,travel,trip,layover,widget,passport
```

The name and subtitle are searched already, so their words aren't repeated. No names of airlines or other apps: guideline 2.3.7 forbids it.

### Description (4000)

<!-- store:description -->
> Keepsky follows your flights from check-in to the baggage belt, and keeps every one of them afterwards: a pass, a line on your globe and a page in your logbook. Add a flight by its number, by scanning your boarding pass, from your calendar or from a confirmation email.
>
> GOOD TO KNOW FIRST
> For real schedules, gates and delays, add your own AeroDataBox key in Settings. AeroDataBox is a separate service and has a free plan. Without a key, flights you look up are made up and marked Demo, so you can try every screen.
>
> FOLLOW A FLIGHT
> • Each step in the airport's own time: check-in, boarding, takeoff, landing, bags
> • Alerts for delays, new gates, boarding and when to leave for the airport
> • Your next flight on the Lock Screen, in the Dynamic Island, in widgets and in Control Center
> • Where each time and gate came from, and how old it is
>
> SEE WHAT MAY COME
> • A delay forecast that gives its reasons: a late plane, the weather, the airport
> • A likely gate before the real one is known, always marked as a prediction
> • Airport weather in plain words
> • A connection check: how long you have, and the walk from gate to gate
> • Which side of the plane gets the sun, and when it rises or sets
>
> WHEN IT GOES WRONG
> • What the airline may owe you after a long delay or a cancellation, under EU, UK, US and Indian rules
> • Other flights on the same route
>
> KEEP IT
> • A keepsake pass for each flight, stamped when you land. A souvenir, not a boarding pass
> • Your plane in 3D: turn it around and look at it from any side
> • Passport: distance, hours, airports, countries and planes, with a year in review
> • Bring your history from a spreadsheet or another logbook, and take it out again at any time
>
> SHARE IT, IF YOU LIKE
> • A live page for one flight that family can open in any browser. It ends by itself after landing
> • A feed for photos from your flights, with likes and comments
> • Friends: connect with a link or a code, and compare how far you have both flown. Only totals are shared, and only when you both say yes
>
> YOURS
> • No ads and no tracking. The feed needs a name you pick, no email and no password. The rest needs no account
> • Your flights stay on your device. If you sync them, they are encrypted before they leave it
> • Black by default, with a light look in Settings
>
> For iPhone and iPad. In English, Spanish, French, German, Japanese, Hindi and Simplified Chinese.
>
> Keepsky isn't connected to any airline or airport. On the day, go by what they tell you.

**Add this only when the live-plane permissions are in writing** (after "FOLLOW A FLIGHT"):

<!-- store:optional -->
> THE SKY ABOVE YOU
> • Point your phone up and see which planes are over you, how high they are and which way they are going
> • Watch your own plane on a satellite Earth, with the path it has flown
> • Positions come from volunteers' receivers, so some planes and some places are missing

Leave out: Premium and prices (it is off), the Apple Watch app and the Mac app (not in this build), Wallet passes (switched off), other phone systems (guideline 2.3.10), and any count of users, planes or airports.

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
| Profanity, horror, alcohol, tobacco, drugs, dating | None | |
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
| Identifiers › Device ID | Counters per IP address and device key, against abuse, about 2 days | No | **Missing** |
| Contacts | Who you follow, block and are friends with. Apple's definition includes a "social graph". The address book is never read | Yes | **Missing** |
| User Content › Photos or Videos | Feed photos, profile picture | Yes | Yes |
| User Content › Other User Content | Captions, comments, likes, bio, reports | Yes | Yes |
| Other Data › Other Data Types | Flight tags, home airport, totals for comparing, watched flights, linked devices' names | Yes | Yes |

Add the two missing entries (`NSPrivacyCollectedDataTypeContacts`, linked; `NSPrivacyCollectedDataTypeDeviceID`, not linked) before the upload, so that the label and the manifest say the same.

**Not collected, and why:**

- *Location.* It never goes to our server. The sky view sends it straight to adsb.fi, which is not a partner whose code is in the app, so by Apple's definition it isn't collected by us. The privacy policy says it openly. If you would rather be on the safe side, declare Precise Location, App Functionality, not linked, in both places.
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
> Keepsky is a flight tracker and logbook. No account or key is needed to review it.
>
> DEMO MODE. On the welcome screen, tap Continue and then "Try a demo trip" under "Just looking?". It adds made-up flights, marked Demo, that follow the real clock: one in the air, one boarding soon with a tight connection, one delayed, one cancelled and some past ones. Every screen can be seen with them. Remove them in one tap on the banner in Flights.
> - Flights (dock): tap the flight in the air for its map, times, delay forecast, connection, airport weather, the plane in 3D (aircraft card) and the keepsake pass.
> - The cancelled flight shows "Your rights" and other flights on the route.
> - Passport (dock): totals, year in review, prints.
> - Add a flight with the search button. In demo mode any flight number gives a made-up flight, marked Demo.
> - The + in the dock posts a photo to the feed.
>
> REAL FLIGHTS use the person's own key for AeroDataBox, a separate schedule service (Settings > Flight data). It is optional, we sell nothing, and the app says which mode it is in.
>
> FEED (user content). Tap Feed in the dock. Reading needs no account. The first post, comment or name shows the feed rules with I agree; then pick a display name. There is no email or password.
> - Report and Block: the ... menu on each post, touch and hold on a comment, the ... menu on a profile.
> - Delete the account and everything in it: the person icon in the feed > Delete my feed account.
> - Rules, privacy policy and contact are in the same menu.
> - Slurs and web links are refused when posting. Anything three people report is hidden until we look. We read the reports every day and remove bad content and ban the account within 24 hours.
>
> FRIENDS. Open Friends from the feed. Connecting needs two devices, each with a display name: one shows a link or code, the other enters it, the first says yes.
>
> PERMISSIONS are asked for only when used: camera (boarding pass, sky camera), location (Sky, When to leave), calendar, notifications, add to Photos. Everything else works if they are refused.
>
> No purchases, ads, analytics or tracking. Airlines appear as two-letter tiles; there are no airline logos. Contact: keepsky@mahakf.xyz

Add this when live planes are on, and send Apple the written permissions if they ask:

> SKY (dock) shows the planes near the device from adsb.fi. Allow location. Some places have no coverage. We have written permission from the data provider.

Check each path in these notes on the build you submit. They were written from the code, not by tapping through the app.

## 7. Screenshots

Apple changed the sizes. Its page now asks for the **medium** iPhone size, and for iPad 13-inch because the app runs on iPad. Up to 10 pictures per size, PNG or JPEG, no transparency.

| Set | Size | Needed | How |
| --- | --- | --- | --- |
| iPhone, medium Dynamic Island (iPhone 17 Pro) | 1206 × 2622 | **Yes** | `ios-tests` with `store_sizes` **off** |
| iPhone, large Dynamic Island (iPhone 17 Pro Max) | 1320 × 2868 | Yes in practice: without it Apple asks for the older 6.5-inch size | `ios-tests` with `store_sizes` **on** (1290 × 2796 if the runner has only a 15 Pro Max) |
| iPad 13-inch | 2064 × 2752 | **Yes** | Not made yet, see below |

The two iPhone sets are the same pictures from two runs: Actions › ios-tests › Run workflow, `screens_only` on, and this in `shots`:

```
^(black-02|black-06|look-04|look-06|03-long|05-tight|black-01|friends-02|black-04|01-my)
```

The run's own log still says that App Store Connect refuses 1206 × 2622. That was true before; Apple's page lists it now.

**Order, and the line above each picture if you add one:**

| | Shot in `tools/screenshots.sh` | Shows | Line |
| --- | --- | --- | --- |
| 1 | `black-06-flight` | A flight in the air, black look | From gate to gate |
| 2 | `look-04-pass-in-the-air` | The keepsake pass | Keep a pass from every flight |
| 3 | `look-06-plane-dark` | The plane in 3D | The plane you flew on |
| 4 | `03-long-delay-your-rights` | A long delay | Know what you may be owed |
| 5 | `05-tight-connection` | The connection check | Will you make it? |
| 6 | `black-04-passport` | Totals and globe | Every flight adds up |
| 7 | `black-01-feed` | The feed, with the dock | Photos from the window |
| 8 | `friends-02-compare` | Two friends compared | Who has flown further? |
| Spare | `black-02-flights`, `01-my-flights` | The list of flights | |
| Only with permission | `black-03-sky`, `sky-10-glass` | Planes over you | What's up there? |

Before you upload: the demo flights must be marked as they are in the app, no real airline's name or code may show, every photo in the sample feed must be yours to use, and the picture has to match the build you submit.

**iPad.** The script's `ipad-` shots use an 11-inch iPad, whose size alone isn't enough. For the 13-inch set, change `"Pro 11"` to `"Pro 13"` in the iPad part of `tools/screenshots.sh` and run with `^ipad-`. Use `ipad-01-flights-portrait-dark`, `ipad-03-rights-portrait-light`, `ipad-05-connection-landscape-dark` and `ipad-06-friends-landscape-dark`. Check them by eye.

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

The rule about being under 13 is in the privacy policy, but not yet in the list the app shows.

## 10. Later versions

- **Mac.** The Mac app ([MAC.md](MAC.md)) has its own bundle ID, so it needs its own App Store record, 16:10 pictures (for example 2880 × 1800) and a trial on a real Mac. It shows AeroDataBox data with no credit yet.
- **Apple Watch.** Tick `with_watch` in the release workflow, register the two watch IDs, and add watch pictures (for example 416 × 496).
- **Wallet passes.** Need a pass certificate from the paid account ([WALLET.md](WALLET.md)).
- **Premium.** Apple's own in-app purchase, commercial licences for the data, and a new privacy policy, label and review notes.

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
