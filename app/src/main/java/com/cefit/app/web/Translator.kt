package com.cefit.app.web

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/** Translates a recipe on the phone itself (ML Kit): the text goes nowhere; only the first time, the language is downloaded. */
class Translator(@Suppress("unused") private val context: Context) {
    /** Whether it knows how to go from one language to the other (two-letter codes). */
    fun knows(from: String, to: String): Boolean = from != to && TranslateLanguage.fromLanguageTag(from) != null && TranslateLanguage.fromLanguageTag(to) != null

    /** Whether both languages are already on the phone, so nothing has to be downloaded. English always is: everything goes through it. */
    suspend fun ready(from: String, to: String): Boolean {
        val there = RemoteModelManager.getInstance().getDownloadedModels(TranslateRemoteModel::class.java).await().map { it.language }.toSet() + TranslateLanguage.ENGLISH
        return TranslateLanguage.fromLanguageTag(from) in there && TranslateLanguage.fromLanguageTag(to) in there
    }

    /** The same lines in the other language, one for one. Downloads what it needs; throws if it cannot. */
    suspend fun translate(lines: List<String>, from: String, to: String): List<String> {
        if (!knows(from, to)) throw IOException("No such languages")
        val options = TranslatorOptions.Builder().setSourceLanguage(TranslateLanguage.fromLanguageTag(from)!!).setTargetLanguage(TranslateLanguage.fromLanguageTag(to)!!).build()
        return Translation.getClient(options).use { client ->
            // The screen has said what it takes before asking for it.
            client.downloadModelIfNeeded(DownloadConditions.Builder().build()).await()
            lines.map { line -> Kitchen.checked(line, client.translate(Kitchen.spelled(line, from)).await()) }
        }
    }

    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { go ->
        addOnSuccessListener { go.resume(it) }
        addOnFailureListener { go.resumeWithException(it) }
        addOnCanceledListener { go.cancel() }
    }
}

/** What a translator does not know of kitchens: the short forms of the measures; and what it must not touch: the numbers. */
internal object Kitchen {
    private val short = mapOf(
        "de" to listOf("EL" to "Esslöffel", "TL" to "Teelöffel", "(?:Pck|Pkt|Pkg|Pk)\\.?" to "Packung", "Stk\\.?" to "Stück", "Msp\\." to "Messerspitze", "Min\\." to "Minuten", "Std\\." to "Stunden", "Pr\\." to "Prise", "ca\\." to "etwa", "evtl\\." to "eventuell", "ggf\\." to "eventuell"),
        "en" to listOf("tbsps?" to "tablespoons", "tsps?" to "teaspoons", "mins?" to "minutes", "hrs?" to "hours", "oz" to "ounces", "lbs?" to "pounds"),
    )

    fun spelled(line: String, from: String): String {
        var text = line.replace(Regex("\\((n|e|en)\\)"), "$1")
        short[from].orEmpty().forEach { (brief, whole) -> text = text.replace(Regex("(?<![\\p{L}])$brief(?![\\p{L}])"), whole) }
        return text
    }

    private fun numbers(text: String) = Regex("\\d+(?:[.,]\\d+)?|[½¼¾⅓⅔]").findAll(text).map { it.value.replace(',', '.').toDoubleOrNull()?.toString() ?: it.value }.sorted().toList()

    /** A number lost on the way makes a wrong recipe: then the line stays as its cook wrote it. */
    fun checked(original: String, translated: String): String =
        if (translated.isBlank() || numbers(original) != numbers(translated)) original else translated.trim()
}
