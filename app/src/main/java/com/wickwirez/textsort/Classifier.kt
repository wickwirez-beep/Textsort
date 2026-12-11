package com.wickwirez.textsort

/** Normalizes a sender so "+1 (555) 123-4567" and "5551234567" are the same sender. */
fun senderKey(address: String): String {
    val a = address.trim()
    if (a.any { it.isLetter() }) return a.lowercase()
    val digits = a.filter { it.isDigit() }
    return if (digits.length >= 7) digits.takeLast(10) else digits.ifEmpty { a }
}

/**
 * On-device, rule-based sorter. Every rule that matches adds its weight to its category;
 * the highest total (at least 3) wins, ties go to the earlier category in [priority].
 * Nothing leaves the phone.
 */
object Classifier {
    private class Rule(val cat: Category, val weight: Int, val re: Regex)

    // One rule per line: r(Category, weight, "regex"). Keep it on one line (a test script parses these).
    private fun r(cat: Category, weight: Int, pattern: String) =
        Rule(cat, weight, Regex(pattern, RegexOption.IGNORE_CASE))

    private val priority = listOf(
        Category.SCAM, Category.CODES, Category.BILLS, Category.BANKING, Category.ORDERS,
        Category.TRAVEL, Category.HEALTH, Category.ALERTS, Category.PROMOS
    )

    private val rules: List<Rule> = listOf(
        // ---- Verification codes ----
        r(Category.CODES, 6, "\\b(?:verification|security|confirmation|login|log-in|sign-in|one[- ]time|authentication|access)\\s+(?:code|pin|passcode|number)\\b"),
        r(Category.CODES, 6, "\\b(?:otp|passcode|2fa)\\b"),
        r(Category.CODES, 5, "\\b(?:your|the)\\s+(?:[a-z0-9]+\\s+){0,2}code\\s+(?:is|was)\\b"),
        r(Category.CODES, 4, "\\bcode\\s*(?:is|:)?\\s*\\d{4,8}\\b"),
        r(Category.CODES, 5, "\\b\\d{4,8}\\s+is\\s+your\\b"),
        r(Category.CODES, 6, "\\bg-\\d{6}\\b"),
        r(Category.CODES, 3, "\\b(?:do not|don't|never)\\s+share\\b"),
        r(Category.CODES, 3, "\\bexpires?\\s+in\\s+\\d+\\s*(?:min|mins|minute|minutes)\\b"),

        // ---- Banking & money ----
        r(Category.BANKING, 4, "\\b(?:debit|credit)\\s+card\\b"),
        r(Category.BANKING, 4, "\\b(?:ending|ends)\\s+(?:in\\s+)?\\d{4}\\b"),
        r(Category.BANKING, 4, "\\b(?:acct|account)\\s*(?:#\\s*)?[x*]{2,}\\d{3,4}\\b"),
        r(Category.BANKING, 4, "\\b(?:available|current|account)\\s+balance\\b"),
        r(Category.BANKING, 3, "\\b(?:deposit|deposited|withdrawal|withdrawn|transferred|zelle|venmo|cash\\s?app|paypal|overdraft|overdrawn)\\b"),
        r(Category.BANKING, 3, "\\b(?:bank|credit union|checking|savings|fcu|chase|wells fargo|bank of america|capital one|usaa|amex|american express|chime|navy federal)\\b"),
        r(Category.BANKING, 4, "\\b(?:fraud alert|suspicious (?:activity|transaction|charge)|transaction alert|unusual activity)\\b"),
        r(Category.BANKING, 4, "\\b(?:purchase|charge|charged|payment|transaction)\\b[\\s\\S]{0,40}\\$\\s?\\d"),
        r(Category.BANKING, 3, "\\b(?:was|were|has been)\\s+(?:approved|declined|posted)\\b"),

        // ---- Bills & payments due ----
        r(Category.BILLS, 5, "\\b(?:payment|amount|balance|bill|account)\\s+(?:is\\s+)?(?:now\\s+)?(?:due|past due|overdue)\\b"),
        r(Category.BILLS, 5, "\\b(?:bill|statement|invoice)\\s+(?:is\\s+)?(?:now\\s+)?(?:ready|available)\\b"),
        r(Category.BILLS, 4, "\\b(?:autopay|auto-pay|scheduled payment|payment\\s+(?:received|posted|scheduled|reminder|confirmation))\\b"),
        r(Category.BILLS, 4, "\\bdue\\s+(?:on|by|date|today|tomorrow)\\b"),
        r(Category.BILLS, 3, "\\b(?:minimum payment|past due|overdue|disconnection|disconnected)\\b"),
        r(Category.BILLS, 2, "\\b(?:electric|water|internet|wireless|utility|utilities|insurance|premium|rent|mortgage|loan)\\b"),
        r(Category.BILLS, 3, "\\b(?:pay (?:your|now|online)|make a payment)\\b"),

        // ---- Orders & deliveries ----
        r(Category.ORDERS, 2, "\\b(?:order|package|parcel|shipment)\\b"),
        r(Category.ORDERS, 4, "\\b(?:shipped|out for delivery|delivered|delivery (?:attempt|update|scheduled|window)|arriving (?:today|tomorrow|soon)|on its way|on the way|dispatched|tracking)\\b"),
        r(Category.ORDERS, 3, "\\b(?:ups|fedex|usps|dhl|amazon|walmart|target|doordash|uber ?eats|instacart|grubhub|temu|etsy|ebay|best buy|home depot|lowe's)\\b"),
        r(Category.ORDERS, 5, "\\b1Z[0-9A-Z]{16}\\b"),
        r(Category.ORDERS, 3, "\\b(?:pickup|pick-up|curbside)\\b"),
        r(Category.ORDERS, 3, "\\byour (?:[a-z]+ )?order\\b"),

        // ---- Travel & rides ----
        r(Category.TRAVEL, 5, "\\b(?:flight|boarding|gate\\s+[a-z]?\\d+|seat\\s+\\d+[a-f])\\b"),
        r(Category.TRAVEL, 2, "\\b(?:airlines?|delta|southwest|jetblue|frontier|spirit|united airlines|american airlines|alaska air)\\b"),
        r(Category.TRAVEL, 3, "\\b(?:reservation|booking|check-?in|check-?out|hotel|resort|airbnb|vrbo|marriott|hilton|hyatt|expedia)\\b"),
        r(Category.TRAVEL, 5, "\\b(?:your (?:uber|lyft)|your driver|driver (?:is|has)|your ride|trip receipt)\\b"),
        r(Category.TRAVEL, 3, "\\b(?:uber|lyft)\\b"),
        r(Category.TRAVEL, 3, "\\b(?:rental car|avis|hertz|enterprise rent)\\b"),

        // ---- Health & appointments ----
        r(Category.HEALTH, 5, "\\b(?:appointment|appt)\\b"),
        r(Category.HEALTH, 6, "\\b(?:prescription|refill|rx)\\b"),
        r(Category.HEALTH, 4, "\\b(?:pharmacy|medication)\\b"),
        r(Category.HEALTH, 3, "\\b(?:doctor|clinic|hospital|patient|lab results?|test results?|telehealth|dental|dentist|medical|mychart|urgent care|vaccine|physician)\\b"),
        r(Category.HEALTH, 3, "\\bdr\\.\\s+[a-z]"),
        r(Category.HEALTH, 3, "\\b(?:cvs|walgreens|humana|aetna|cigna|bcbs|blue cross|medicare|kaiser|unitedhealth|quest diagnostics|labcorp)\\b"),
        r(Category.HEALTH, 2, "\\breply\\s+(?:c|yes|1|confirm)\\s+to\\s+confirm\\b"),

        // ---- Alerts & notices ----
        r(Category.ALERTS, 5, "\\b(?:weather alert|severe (?:weather|thunderstorm)|thunderstorm warning|tornado|flash flood|flood (?:warning|watch)|winter (?:storm|weather)|amber alert|emergency alert|evacuat\\w+|boil water)\\b"),
        r(Category.ALERTS, 3, "\\b(?:outage|power restored|service (?:alert|update|notice|disruption)|maintenance|road closure)\\b"),
        r(Category.ALERTS, 2, "\\b(?:school|isd|district|campus|closure|cancelled|canceled|delayed|dismissal)\\b"),
        r(Category.ALERTS, 2, "\\b(?:county|city of|department of|dmv|court|jury duty|sheriff|police)\\b"),
        r(Category.ALERTS, 1, "\\b(?:notice|reminder|alert|important)\\b"),

        // ---- Promotions ----
        r(Category.PROMOS, 3, "\\b(?:reply|text|txt)\\s+stop\\b|\\bstop\\s+(?:to|2)\\s+(?:opt[- ]?out|unsubscribe|end|cancel|quit)\\b"),
        r(Category.PROMOS, 2, "\\bmsg\\s*(?:&|and)?\\s*data\\s+rates\\b|\\bmsg\\s*freq\\b|\\bmessage frequency\\b"),
        r(Category.PROMOS, 5, "\\b\\d{1,3}\\s?%\\s*off\\b|\\bsave\\s+\\$?\\d+|\\$\\d+\\s*off\\b"),
        r(Category.PROMOS, 3, "\\b(?:sale|deal|deals|discount|coupon|promo|promotion|offer|exclusive|limited time|free shipping|bogo|clearance|rewards?|shop now|promo code|flash sale|today only|ends (?:today|tonight|soon|sunday))\\b"),
        r(Category.PROMOS, 2, "\\bhttps?://\\S+"),
        r(Category.PROMOS, 2, "\\b(?:vip|loyalty|members?|subscribers?|unsubscribe|opt[- ]?out)\\b"),

        // ---- Suspicious / scams ----
        r(Category.SCAM, 7, "\\b(?:you(?:'ve| have)?\\s+(?:won|been selected)|claim your (?:prize|reward|gift|refund)|you are a winner|lucky winner)\\b"),
        r(Category.SCAM, 6, "\\b(?:unpaid toll|toll (?:balance|charges?|fees?|payment)|outstanding toll)\\b"),
        r(Category.SCAM, 3, "\\b(?:account|card|access|login)\\b[\\s\\S]{0,40}\\b(?:suspended|locked|frozen|compromised|restricted|deactivated|disabled|on hold)\\b"),
        r(Category.SCAM, 4, "\\b(?:bit\\.ly|tinyurl\\.com|t\\.co|goo\\.gl|ow\\.ly|is\\.gd|cutt\\.ly|rb\\.gy|shorturl\\.at|tiny\\.cc|t\\.ly)/"),
        r(Category.SCAM, 5, "https?://[^\\s/]*\\.(?:xyz|top|icu|vip|cc|click|cfd|sbs|buzz|rest|monster)\\b"),
        r(Category.SCAM, 6, "https?://\\d{1,3}(?:\\.\\d{1,3}){3}"),
        r(Category.SCAM, 4, "\\b(?:verify|confirm|update|secure|restore|reactivate)\\s+your\\s+(?:account|identity|information|details|payment|billing|social|ssn|bank|card)\\b"),
        r(Category.SCAM, 6, "\\b(?:irs|social security|ssa|medicare|dmv|fbi|dhs|customs)\\b[\\s\\S]{0,60}\\b(?:refund|suspended|warrant|arrest|penalt\\w*|owe|unpaid|violation|fine|unlawful)\\b"),
        r(Category.SCAM, 4, "\\b(?:package|parcel|delivery)\\b[\\s\\S]{0,60}\\b(?:could not be delivered|unable to deliver|address (?:is )?(?:incomplete|incorrect|invalid|missing)|on hold|failed delivery|redeliver\\w*|reschedule)\\b"),
        r(Category.SCAM, 5, "\\b(?:crypto|bitcoin|btc|usdt|investment opportunity|trading signals?|guaranteed returns?|passive income|work from home|forex)\\b"),
        r(Category.SCAM, 3, "\\b(?:final|urgent|immediate)\\s+(?:notice|action|attention|warning|response)\\b"),
        r(Category.SCAM, 3, "\\b(?:act now|within 24 hours|avoid (?:suspension|penalt\\w*|legal action|additional fees?))\\b"),
        r(Category.SCAM, 6, "\\bwrong number\\b"),
        r(Category.SCAM, 3, "\\bgift\\s?cards?\\b"),
    )

    /** Short codes (up to 6 digits) and alphanumeric senders like "AMZN" are businesses, not people. */
    fun isBusinessSender(address: String): Boolean {
        val hasLetters = address.any { it.isLetter() }
        val digits = address.count { it.isDigit() }
        return hasLetters || digits <= 6
    }

    fun classify(address: String, body: String, isContact: Boolean): Category {
        if (isContact) return Category.PERSONAL

        val scores = HashMap<Category, Int>()
        for (rule in rules) {
            if (rule.re.containsMatchIn(body)) {
                scores[rule.cat] = (scores[rule.cat] ?: 0) + rule.weight
            }
        }

        var best: Category? = null
        var bestScore = 0
        for (c in priority) {
            val s = scores[c] ?: 0
            if (s > bestScore) {
                best = c
                bestScore = s
            }
        }
        if (best != null && bestScore >= 3) return best

        return if (isBusinessSender(address)) Category.OTHER else Category.PERSONAL
    }
}

private val codeIsYour = Regex("\\b(\\d{4,8})\\s+is\\s+your\\b", RegexOption.IGNORE_CASE)
private val codeNear = Regex("\\b(?:code|otp|pin|passcode|password)\\D{0,25}?(\\d{4,8})\\b", RegexOption.IGNORE_CASE)
private val codeGoogle = Regex("\\bG-(\\d{6})\\b", RegexOption.IGNORE_CASE)
private val codeAny = Regex("\\b(\\d{4,8})\\b")

/** Pulls the verification code out of a text like "Your code is 482913", or null if none is found. */
fun extractCode(body: String): String? =
    codeGoogle.find(body)?.groupValues?.get(1)
        ?: codeIsYour.find(body)?.groupValues?.get(1)
        ?: codeNear.find(body)?.groupValues?.get(1)
        ?: codeAny.find(body)?.groupValues?.get(1)
