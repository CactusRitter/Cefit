package com.cefit.app.web

import java.io.IOException
import java.net.Inet6Address
import java.net.InetAddress
import java.net.UnknownHostException
import java.nio.charset.Charset
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/** A recipe as its page gives it. [language] is a two-letter code ("de") when the page says it. */
data class WebRecipe(
    val name: String, val link: String, val ingredients: List<String>, val steps: List<String>, val minutes: Int? = null, val portions: Int? = null,
    val kcal: Int? = null, val protein: Int? = null, val language: String? = null,
)

/** The page opened, but there is no recipe in it that can be read. */
class NoRecipeException : IOException("No recipe in the page")

object WebRecipes {
    private const val MOST = 6L * 1024 * 1024

    /** The first web address in a shared text (browsers send the title and the link together). */
    fun link(shared: String): String? {
        val found = Regex("https?://[^\\s<>\"]+", RegexOption.IGNORE_CASE).find(shared)?.value
            ?: Regex("^(?:www\\.)?[a-z0-9-]+(?:\\.[a-z0-9-]+)+/\\S*$", RegexOption.IGNORE_CASE).find(shared.trim())?.value?.let { "https://$it" } ?: return null
        var link = found.trimEnd('.', ',', ';', ':', '!', '?', '»', '”', '\'')
        // A bracket that was opened before the address does not belong to it.
        while (link.endsWith(")") && link.count { it == ')' } > link.count { it == '(' }) link = link.dropLast(1).trimEnd('.', ',')
        return link.takeIf { it.toHttpUrlOrNull() != null }
    }

    /** The recipe a page carries as data (schema.org `Recipe`, in JSON-LD); null if there is none. */
    fun read(html: String, link: String): WebRecipe? {
        val scripts = Regex("<script[^>]*type\\s*=\\s*[\"']?application/ld\\+json[\"']?[^>]*>(.*?)</script>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).findAll(html)
        val recipe = scripts.firstNotNullOfOrNull { script -> parse(script.groupValues[1])?.let { find(it, 0) } } ?: return null
        val name = text(recipe.opt("name")) ?: return null
        val ingredients = strings(recipe.opt("recipeIngredient") ?: recipe.opt("ingredients")).flatMap { it.lines() }.map { it.trim() }.filter { it.isNotEmpty() }
        val steps = steps(recipe.opt("recipeInstructions"))
        if (ingredients.isEmpty() && steps.isEmpty()) return null
        val total = minutes(recipe.opt("totalTime")) ?: listOfNotNull(minutes(recipe.opt("prepTime")), minutes(recipe.opt("cookTime"))).sum().takeIf { it > 0 }
        val food = recipe.optJSONObject("nutrition")
        val language = (text(recipe.opt("inLanguage")) ?: Regex("<html[^>]*\\slang\\s*=\\s*[\"']?([a-zA-Z]{2})", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1))?.take(2)?.lowercase()
        return WebRecipe(name, link, ingredients, steps, total, portions(recipe.opt("recipeYield")), calories(text(food?.opt("calories"))), number(text(food?.opt("proteinContent"))), language)
    }

    private fun parse(raw: String): Any? {
        val json = raw.trim().removePrefix("<!--").removeSuffix("-->").replace("//<![CDATA[", "").replace("//]]>", "").replace("<![CDATA[", "").replace("]]>", "").trim()
        // Raw line breaks inside a text are not allowed in JSON, and many pages have them; between fields a space is as good.
        return listOf(json, json.replace(Regex("[\\r\\n\\t]+"), " ").replace(Regex(",\\s*([}\\]])"), "$1")).firstNotNullOfOrNull { runCatching { JSONTokener(it).nextValue() }.getOrNull()?.takeIf { v -> v is JSONObject || v is JSONArray } }
    }

    private fun find(node: Any?, depth: Int): JSONObject? = when {
        depth > 6 -> null
        node is JSONArray -> (0 until node.length()).firstNotNullOfOrNull { find(node.opt(it), depth + 1) }
        node is JSONObject -> if (raw(node.opt("@type")).any { it.substringAfterLast('/').equals("Recipe", true) }) node
        else listOf("@graph", "mainEntity", "mainEntityOfPage", "itemListElement", "item").firstNotNullOfOrNull { key -> find(node.opt(key), depth + 1) }
        else -> null
    }

    private fun raw(value: Any?): List<String> = when (value) { is JSONArray -> (0 until value.length()).flatMap { raw(value.opt(it)) }; null, JSONObject.NULL -> emptyList(); is JSONObject -> emptyList(); else -> listOf(value.toString()) }
    private fun strings(value: Any?): List<String> = raw(value).map(::clean).filter { it.isNotEmpty() }
    private fun text(value: Any?): String? = strings(value).firstOrNull()

    private fun steps(value: Any?): List<String> = when (value) {
        is JSONArray -> (0 until value.length()).flatMap { steps(value.opt(it)) }
        is JSONObject -> if (value.has("itemListElement")) steps(value.opt("itemListElement")) else (text(value.opt("text")) ?: text(value.opt("name")) ?: "").lines()
        null, JSONObject.NULL -> emptyList()
        else -> clean(value.toString()).lines()
    }.map { it.trim() }.filter { it.isNotEmpty() }

    private val entities = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ", "deg" to "°", "frac12" to "½", "frac14" to "¼", "frac34" to "¾", "ndash" to "–", "mdash" to "—", "hellip" to "…",
        "aacute" to "á", "eacute" to "é", "iacute" to "í", "oacute" to "ó", "uacute" to "ú", "ntilde" to "ñ", "auml" to "ä", "ouml" to "ö", "uuml" to "ü", "Auml" to "Ä", "Ouml" to "Ö", "Uuml" to "Ü", "szlig" to "ß",
        "Aacute" to "Á", "Eacute" to "É", "iquest" to "¿", "iexcl" to "¡", "rsquo" to "’", "lsquo" to "‘", "ldquo" to "“", "rdquo" to "”", "laquo" to "«", "raquo" to "»", "times" to "×", "egrave" to "è", "agrave" to "à", "ccedil" to "ç",
    )
    private fun decode(text: String) = Regex("&(#x?[0-9a-fA-F]+|[a-zA-Z0-9]+);").replace(text) { m ->
        val code = m.groupValues[1]
        val point = if (code.startsWith("#x", true)) code.drop(2).toIntOrNull(16) else if (code.startsWith("#")) code.drop(1).toIntOrNull() else null
        if (point != null && Character.isValidCodePoint(point)) String(Character.toChars(point)) else entities[code] ?: m.value
    }

    /** Plain text: entities (some pages write them twice), tags, and the paragraphs of a text as lines. */
    private fun clean(text: String): String = decode(decode(text)).replace(Regex("<(?:br|/p|/li|/div)[^>]*>", RegexOption.IGNORE_CASE), "\n").replace(Regex("</?[a-zA-Z][^>]*>"), "")
        .replace(Regex("[ \\t\\u00A0\\u202F]+"), " ").lines().joinToString("\n") { it.trim() }.replace(Regex("\\n{2,}"), "\n").trim()

    private fun minutes(value: Any?): Int? {
        val m = Regex("^P(?:(\\d+)D)?(?:T(?:(\\d+)H)?(?:(\\d+)M)?(?:[\\d.]+S)?)?$", RegexOption.IGNORE_CASE).find(text(value)?.trim() ?: return null) ?: return null
        val (d, h, min) = m.destructured
        return ((d.toIntOrNull() ?: 0) * 1440 + (h.toIntOrNull() ?: 0) * 60 + (min.toIntOrNull() ?: 0)).takeIf { it in 1..2880 }
    }

    /** "4 Portionen", "Para 4 personas", "4". "12 galletas" are twelve things and not twelve portions: then nobody knows. */
    private fun portions(value: Any?): Int? {
        val all = strings(value)
        val people = Regex("(\\d+)[^\\d]*(?:porci|raci|person|comensal|serv|portion|pers\\b)|(?:serves|para|für|for)\\s*(\\d+)", RegexOption.IGNORE_CASE)
        val said = all.firstNotNullOfOrNull { t -> people.find(t)?.let { it.groupValues[1].ifEmpty { it.groupValues[2] }.toIntOrNull() } } ?: all.firstNotNullOfOrNull { it.trim().toDoubleOrNull()?.toInt() }
        return said?.takeIf { it in 1..20 }
    }

    private fun number(text: String?): Int? = text?.let { Regex("\\d+(?:[.,]\\d+)?").find(it)?.value?.replace(',', '.')?.toDoubleOrNull()?.roundToInt() }?.takeIf { it > 0 }
    private fun calories(text: String?): Int? {
        val kcal = text?.let { Regex("([\\d.,]+)\\s*(?:k?cal)", RegexOption.IGNORE_CASE).find(it)?.groupValues?.get(1) }
        val n = number(kcal ?: text) ?: return null
        return (if (kcal == null && text!!.contains("kj", true)) (n / 4.184).roundToInt() else n).takeIf { it in 10..5000 }
    }

    /** Opens the page and reads it. Throws [NoRecipeException], or another [IOException] when it does not open. */
    suspend fun fetch(link: String, http: OkHttpClient): WebRecipe = withContext(Dispatchers.IO) {
        val url = link.toHttpUrlOrNull() ?: throw NoRecipeException()
        // Another app could send any address: none of the home network, also after a redirection.
        val client = http.newBuilder().dns(Outside(http.dns)).callTimeout(30, TimeUnit.SECONDS).addNetworkInterceptor { chain ->
            chain.connection()?.route()?.socketAddress?.address?.let { if (!outside(it)) throw IOException("Not an address of the internet") }
            chain.proceed(chain.request())
        }.build()
        val request = Request.Builder().url(url).header("Accept", "text/html,application/xhtml+xml").header("Accept-Language", Locale.getDefault().toLanguageTag()).build()
        val html = runInterruptible {
            client.newCall(request).execute().use { answer ->
                if (!answer.isSuccessful) throw IOException("The page answered ${answer.code}")
                val source = answer.body.source()
                source.request(MOST + 1)
                val bytes = source.buffer.snapshot(minOf(source.buffer.size, MOST).toInt()).toByteArray()
                val head = String(bytes, 0, minOf(bytes.size, 4096), Charsets.ISO_8859_1)
                val named = answer.body.contentType()?.charset() ?: Regex("charset\\s*=\\s*[\"']?([\\w-]+)", RegexOption.IGNORE_CASE).find(head)?.groupValues?.get(1)?.let { runCatching { Charset.forName(it) }.getOrNull() }
                String(bytes, named ?: Charsets.UTF_8)
            }
        }
        read(html, link) ?: throw NoRecipeException()
    }

    internal fun outside(a: InetAddress): Boolean = !(a.isLoopbackAddress || a.isSiteLocalAddress || a.isLinkLocalAddress || a.isAnyLocalAddress || a.isMulticastAddress || (a is Inet6Address && a.address[0].toInt() and 0xfe == 0xfc))

    private class Outside(private val dns: Dns) : Dns {
        override fun lookup(hostname: String) = dns.lookup(hostname).filter(::outside).ifEmpty { throw UnknownHostException(hostname) }
    }
}
