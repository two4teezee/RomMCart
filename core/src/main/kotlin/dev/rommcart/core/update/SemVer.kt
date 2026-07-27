package dev.rommcart.core.update

/**
 * A minimal semantic-version comparator, enough to answer "is this GitHub release newer than what I'm
 * running?" for our tag scheme (e.g. "0.1", "1.0.0", "0.2-beta.1", "1.0.0-alpha.2").
 *
 * Follows the SemVer precedence rules that matter here:
 *  - the numeric core (dot-separated) is compared field by field, missing fields treated as 0, so
 *    "0.2" > "0.1" and "1.0.0" == "1.0";
 *  - a version WITHOUT a pre-release suffix outranks the same core WITH one, so "1.0.0" > "1.0.0-beta.1";
 *  - two pre-releases compare identifier by identifier — numeric identifiers numerically, others
 *    lexically, numeric ranking below alphanumeric — so "1.0.0-beta.2" > "1.0.0-beta.1".
 * Build metadata (a "+..." suffix) is ignored, per spec.
 */
object SemVer {
    private data class Parsed(val core: List<Int>, val pre: List<String>)

    private fun parse(raw: String): Parsed {
        val cleaned = raw.trim().removePrefix("v").substringBefore('+')
        val dash = cleaned.indexOf('-')
        val corePart = if (dash >= 0) cleaned.substring(0, dash) else cleaned
        val prePart = if (dash >= 0) cleaned.substring(dash + 1) else ""
        val core = corePart.split('.').map { it.trim().toIntOrNull() ?: 0 }
        val pre = if (prePart.isEmpty()) emptyList() else prePart.split('.')
        return Parsed(core, pre)
    }

    /** Standard comparator contract: negative if [a] < [b], positive if [a] > [b], zero if equal. */
    fun compare(a: String, b: String): Int {
        val pa = parse(a)
        val pb = parse(b)
        val n = maxOf(pa.core.size, pb.core.size)
        for (i in 0 until n) {
            val cmp = pa.core.getOrElse(i) { 0 }.compareTo(pb.core.getOrElse(i) { 0 })
            if (cmp != 0) return cmp
        }
        // Equal core. A missing pre-release outranks a present one.
        if (pa.pre.isEmpty() && pb.pre.isEmpty()) return 0
        if (pa.pre.isEmpty()) return 1
        if (pb.pre.isEmpty()) return -1
        val m = maxOf(pa.pre.size, pb.pre.size)
        for (i in 0 until m) {
            val xa = pa.pre.getOrNull(i) ?: return -1 // a fewer identifiers -> lower precedence
            val xb = pb.pre.getOrNull(i) ?: return 1
            val na = xa.toIntOrNull()
            val nb = xb.toIntOrNull()
            val cmp = when {
                na != null && nb != null -> na.compareTo(nb)
                na != null -> -1 // numeric identifiers have lower precedence than alphanumeric
                nb != null -> 1
                else -> xa.compareTo(xb)
            }
            if (cmp != 0) return cmp
        }
        return 0
    }

    /** True when [candidate] is a strictly newer version than [current]. */
    fun isNewer(candidate: String, current: String): Boolean = compare(candidate, current) > 0
}
