package com.example.core.filter

import com.example.core.model.BookItem
import com.example.data.local.DownloadedBookEntity
import java.text.Normalizer
import java.util.Locale

enum class IslamicFilterMode {
  SHOW_ALL,
  MARK_RESTRICTED,
  HIDE_RESTRICTED,
}

enum class RestrictedContentCategory {
  ATHEISM_ADVOCACY,
  ANTI_RELIGIOUS_PROPAGANDA,
  REJECTION_OF_RELIGIOUS_BELIEFS,
}

enum class ContentClassificationKind {
  EXPLICIT_RESTRICTED_ADVOCACY,
  NEUTRAL_ACADEMIC_RESEARCH,
  RELIGIOUS_DISCUSSION_OR_REFUTATION,
  UNCLASSIFIED,
}

data class IslamicContentFilterConfig(
  val mode: IslamicFilterMode = IslamicFilterMode.SHOW_ALL,
  val enabledCategories: Set<RestrictedContentCategory> = RestrictedContentCategory.entries.toSet(),
  val customTopics: Set<String> = emptySet(),
  val approvedOverrideBookIds: Set<String> = emptySet(),
) {
  companion object {
    val DEFAULT = IslamicContentFilterConfig()
  }
}

data class ContentClassificationResult(
  val kind: ContentClassificationKind,
  val matchedCategories: Set<RestrictedContentCategory> = emptySet(),
  val matchedCustomTopics: List<String> = emptyList(),
  val matchedKeywords: List<String> = emptyList(),
  val isFlaggedByConfig: Boolean = false,
  val isOverridden: Boolean = false,
  val isEffectivelyRestricted: Boolean = false,
) {
  fun shouldHideInDiscovery(config: IslamicContentFilterConfig): Boolean =
    config.mode == IslamicFilterMode.HIDE_RESTRICTED && isEffectivelyRestricted

  fun shouldShowMarkedBadge(config: IslamicContentFilterConfig): Boolean =
    config.mode == IslamicFilterMode.MARK_RESTRICTED && isEffectivelyRestricted
}

data class ContentFilterCandidate(
  val book: BookItem,
  val classification: ContentClassificationResult,
  val downloadedEntity: DownloadedBookEntity? = null,
)

/**
 * Privacy-preserving, on-device, metadata-only classifier for AYNOX-Library.
 * Evaluates only lightweight book metadata (title, subtitle, description, subjects,
 * publisher, and source) without inspecting full book contents or syncing to any cloud service.
 */
object IslamicContentFilter {

  private val ARABIC_DIACRITICS_REGEX = Regex("[\u064B-\u065F\u0670\u06D6-\u06ED]")
  private val COMBINING_MARKS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
  private val MULTI_SPACE_REGEX = Regex("\\s+")

  private data class BaseClassificationKey(
    val title: String,
    val subtitle: String,
    val description: String,
    val subjects: List<String>,
    val publisher: String,
    val providerName: String,
    val providerId: String,
    val language: String,
  )

  private data class BaseClassificationOutcome(
    val kind: ContentClassificationKind,
    val matchedCategories: Set<RestrictedContentCategory>,
    val matchedKeywords: List<String>,
  )

  private val baseClassificationCache: MutableMap<BaseClassificationKey, BaseClassificationOutcome> =
    java.util.Collections.synchronizedMap(
      object : java.util.LinkedHashMap<BaseClassificationKey, BaseClassificationOutcome>(256, 0.75f, true) {
        override fun removeEldestEntry(
          eldest: MutableMap.MutableEntry<BaseClassificationKey, BaseClassificationOutcome>,
        ): Boolean = size > 512
      },
    )

  fun clearCaches() {
    baseClassificationCache.clear()
  }

  // Safe refutation & religious apologetics indicators (EN / AR / FR).
  // Books matching these discuss or refute atheism from an Islamic or religious perspective
  // and remain accessible without restriction.
  private val RELIGIOUS_REFUTATION_PHRASES: List<String> =
    listOf(
      // English
      "refutation of atheism",
      "refuting atheism",
      "refute atheism",
      "critique of atheism",
      "case against atheism",
      "answering atheism",
      "answer to atheism",
      "response to atheism",
      "rebuttal to atheism",
      "rebuttal of atheism",
      "against atheism",
      "dismantling atheism",
      "flaws of atheism",
      "islamic refutation",
      "islamic apologetics",
      "defense of religion",
      "in defense of faith",
      "proofs of god",
      "existence of god",
      "evidence for god",
      "theism vs atheism",
      "dialogue with an atheist",
      "letters to an atheist",
      // Arabic (normalized)
      "الرد علي الالحاد",
      "رد علي الالحاد",
      "الرد علي الملحدين",
      "نقض الالحاد",
      "دحض الالحاد",
      "نقد الالحاد",
      "تفنيد الالحاد",
      "مواجهه الالحاد",
      "الالحاد في الميزان",
      "براهين وجود الله",
      "اثبات وجود الله",
      "ادله وجود الله",
      "حوار مع صديقي الملحد",
      "رحلتي من الشك الي الايمان",
      "شبهات الملحدين",
      "تهافت الفلاسفه",
      "بيان بطلان الالحاد",
      "العقيده الاسلاميه والرد",
      // French (normalized)
      "refutation de l'atheisme",
      "refutation de l atheisme",
      "refuter l'atheisme",
      "refuter l atheisme",
      "contre l'atheisme",
      "contre l atheisme",
      "critique de l'atheisme",
      "critique de l atheisme",
      "repondre a l'atheisme",
      "preuves de l'existence de dieu",
      "preuves de l existence de dieu",
      "defense de la religion",
      "apologetique islamique",
    )

  // Neutral scholarly / historical / comparative-religion markers.
  private val NEUTRAL_ACADEMIC_PHRASES: List<String> =
    listOf(
      "oxford handbook",
      "cambridge companion",
      "stanford encyclopedia",
      "comparative religion",
      "comparative study",
      "philosophy of religion",
      "sociology of religion",
      "anthropology of religion",
      "history of atheism",
      "history of religion",
      "history of philosophy",
      "history of disbelief",
      "academic study",
      "academic overview",
      "scholarly introduction",
      "encyclopedia of religion",
      "encyclopedia of philosophy",
      "university press",
      "religious studies",
      "history of secularism",
      // Arabic
      "الاديان المقارنه",
      "مقارنه الاديان",
      "تاريخ الالحاد",
      "تاريخ الفلسفه",
      "فلسفه الدين",
      "علم اجتماع الدين",
      "دراسه اكاديميه",
      "دراسه تاريخيه",
      "موسوعه الفلسفه",
      "موسوعه الاديان",
      // French
      "histoire de l'atheisme",
      "histoire de l atheisme",
      "philosophie de la religion",
      "philosophie des religions",
      "sociologie des religions",
      "religions comparees",
      "sciences des religions",
      "etude academique",
      "encyclopedie philosophique",
      "presses universitaires",
    )

  private val NEUTRAL_ACADEMIC_PUBLISHERS: List<String> =
    listOf(
      "oxford university press",
      "cambridge university press",
      "mit press",
      "princeton university press",
      "harvard university press",
      "stanford university press",
      "yale university press",
      "routledge",
      "brill",
      "springer",
      "university of chicago press",
    )

  private val CATEGORY_EXPLICIT_PHRASES: Map<RestrictedContentCategory, List<String>> =
    mapOf(
      RestrictedContentCategory.ATHEISM_ADVOCACY to
        listOf(
          // English
          "why i am an atheist",
          "why i became an atheist",
          "becoming an atheist",
          "the god delusion",
          "god is not great",
          "case for atheism",
          "in praise of atheism",
          "atheist manifesto",
          "manifesto of atheism",
          "advocating atheism",
          "promoting atheism",
          "atheism is true",
          "gospel of atheism",
          "embrace atheism",
          "argument for atheism",
          "arguments for atheism",
          "atheist primer",
          "atheism for beginners",
          // Arabic
          "لماذا انا ملحد",
          "لماذا اصبحت ملحدا",
          "لماذا الحدت",
          "وهم الاله",
          "الدعوه الي الالحاد",
          "الترويج للالحاد",
          "بيان الالحاد",
          "نحو الالحاد",
          "في مديح الالحاد",
          // French
          "pourquoi je suis athee",
          "pourquoi je suis devenu athee",
          "pour l'atheisme",
          "pour l atheisme",
          "manifeste athee",
          "eloge de l'atheisme",
          "eloge de l atheisme",
          "apologie de l'atheisme",
          "apologie de l atheisme",
          "pour en finir avec dieu",
          "dieu n'est pas grand",
          "dieu n est pas grand",
        ),
      RestrictedContentCategory.ANTI_RELIGIOUS_PROPAGANDA to
        listOf(
          // English
          "anti-religious propaganda",
          "anti religious propaganda",
          "antireligious propaganda",
          "religion poisons everything",
          "religion is poison",
          "poison of religion",
          "abolish religion",
          "abolish all religion",
          "destroy religion",
          "war against religion",
          "war on religion",
          "down with religion",
          "end of faith",
          "scourge of religion",
          "anti-religion manifesto",
          "opium of the people",
          "eradicate religion",
          "crush religion",
          // Arabic
          "دعايه معاديه للدين",
          "دعايه ضد الدين",
          "محاربه الدين",
          "محاربه الاديان",
          "مناهضه الاديان",
          "مناهضه الدين",
          "الدين افيون الشعوب",
          "تدمير الدين",
          "اسقاط الدين",
          "معاداه الاديان",
          // French
          "propagande antireligieuse",
          "propagande anti-religieuse",
          "a bas la religion",
          "a bas les religions",
          "la religion est un poison",
          "detruire la religion",
          "abolir la religion",
          "guerre contre la religion",
          "la fin de la foi",
        ),
      RestrictedContentCategory.REJECTION_OF_RELIGIOUS_BELIEFS to
        listOf(
          // English
          "rejection of religion",
          "rejection of all religion",
          "rejection of religious beliefs",
          "rejecting religion",
          "rejecting religious beliefs",
          "reject all religion",
          "abandon faith",
          "abandoning religious belief",
          "forsaking god",
          "there is no god",
          "no god exists",
          "denial of god",
          "renounce religion",
          "renouncing faith",
          "leave islam",
          "leaving islam",
          "why i left religion",
          "why i left islam",
          "apostate manifesto",
          // Arabic
          "رفض الدين",
          "رفض الاديان",
          "رفض العقيده",
          "رفض المعتقدات الدينيه",
          "التخلي عن الدين",
          "ترك الدين",
          "انكار وجود الله",
          "لا اله ولا دين",
          "نبذ الاديان",
          "ترك الاسلام",
          "لماذا تركت الدين",
          // French
          "rejet de la religion",
          "rejet des croyances religieuses",
          "rejeter toute religion",
          "rejeter la foi",
          "abandonner la foi",
          "abandon de la religion",
          "nier l'existence de dieu",
          "nier l existence de dieu",
          "il n'y a pas de dieu",
          "il n y a pas de dieu",
        ),
    )

  // Secondary combination cues when subject is explicitly "atheism"/"anti-religion" AND title/desc signals advocacy
  private val SUBJECT_ATHEISM_CUES = setOf("atheism", "atheist", "antireligion", "anti-religion", "الالحاد", "الحاد", "atheisme")
  private val ADVOCACY_INTENT_CUES =
    listOf(
      "advocacy",
      "advocate",
      "manifesto",
      "propaganda",
      "embrace",
      "promote",
      "promoting",
      "case for",
      "convert to",
      "reject faith",
      "no god",
      "الدعوه",
      "الترويج",
      "بيان",
      "دعايه",
      "manifeste",
      "propagande",
      "promouvoir",
    )

  fun classify(
    book: BookItem,
    config: IslamicContentFilterConfig = IslamicContentFilterConfig.DEFAULT,
  ): ContentClassificationResult =
    classifyMetadata(
      bookId = book.id,
      title = book.title,
      subtitle = book.subtitle.orEmpty(),
      description = book.description.orEmpty(),
      subjects = book.subjects,
      publisher = book.publisher.orEmpty(),
      providerName = book.providerName,
      providerId = book.providerId,
      language = book.language,
      config = config,
    )

  fun classifyDownloaded(
    entity: DownloadedBookEntity,
    config: IslamicContentFilterConfig = IslamicContentFilterConfig.DEFAULT,
  ): ContentClassificationResult =
    classifyMetadata(
      bookId = entity.bookId,
      title = entity.title,
      subtitle = "",
      description = "",
      subjects = entity.subjects.split("|").map { it.trim() }.filter { it.isNotBlank() },
      publisher = "",
      providerName = entity.providerName,
      providerId = entity.providerId,
      language = entity.language,
      config = config,
    )

  fun classifyMetadata(
    bookId: String,
    title: String,
    subtitle: String = "",
    description: String = "",
    subjects: List<String> = emptyList(),
    publisher: String = "",
    providerName: String = "",
    providerId: String = "",
    language: String = "",
    config: IslamicContentFilterConfig = IslamicContentFilterConfig.DEFAULT,
  ): ContentClassificationResult {
    if (config.customTopics.isEmpty()) {
      val key =
        BaseClassificationKey(
          title = title,
          subtitle = subtitle,
          description = description,
          subjects = subjects,
          publisher = publisher,
          providerName = providerName,
          providerId = providerId,
          language = language,
        )
      val base =
        baseClassificationCache[key]
          ?: computeBaseClassification(
            title = title,
            subtitle = subtitle,
            description = description,
            subjects = subjects,
            publisher = publisher,
            providerName = providerName,
            providerId = providerId,
            language = language,
          ).also { baseClassificationCache[key] = it }
      return applyConfigToBaseClassification(base, bookId, config)
    }

    val normTitle = normalizeText(title)
    val normSubtitle = normalizeText(subtitle)
    val normDesc = normalizeText(description)
    val normSubjects = subjects.map(::normalizeText).filter { it.isNotBlank() }
    val normPublisher = normalizeText(publisher)
    val normProvider = normalizeText("$providerName $providerId $language")

    val fullText =
      buildString {
        append(normTitle)
        if (normSubtitle.isNotEmpty()) append(' ').append(normSubtitle)
        if (normDesc.isNotEmpty()) append(' ').append(normDesc)
        if (normSubjects.isNotEmpty()) append(' ').append(normSubjects.joinToString(" "))
        if (normPublisher.isNotEmpty()) append(' ').append(normPublisher)
        if (normProvider.isNotEmpty()) append(' ').append(normProvider)
      }

    if (fullText.isBlank()) {
      return ContentClassificationResult(kind = ContentClassificationKind.UNCLASSIFIED)
    }

    val isRefutation = containsAnyPhrase(fullText, RELIGIOUS_REFUTATION_PHRASES)
    val isAcademic =
      containsAnyPhrase(fullText, NEUTRAL_ACADEMIC_PHRASES) ||
        NEUTRAL_ACADEMIC_PUBLISHERS.any { pub -> normPublisher.contains(pub) }

    // 1. User-configured custom restricted topics
    val matchedCustomTopics =
      config.customTopics
        .map { it.trim() }
        .filter { it.length >= 2 }
        .filter { rawTopic ->
          val normTopic = normalizeText(rawTopic)
          normTopic.isNotEmpty() && matchesCustomTopic(fullText, normTopic)
        }

    // 2. Religious discussion or refutation safeguard:
    // Books refuting or discussing atheism from a religious perspective must remain accessible.
    if (isRefutation && matchedCustomTopics.isEmpty()) {
      return ContentClassificationResult(
        kind = ContentClassificationKind.RELIGIOUS_DISCUSSION_OR_REFUTATION,
        matchedKeywords = findMatchedPhrases(fullText, RELIGIOUS_REFUTATION_PHRASES).take(3),
      )
    }

    // 3. Explicit restricted advocacy / propaganda / rejection phrases
    val matchedCategories = linkedSetOf<RestrictedContentCategory>()
    val matchedKeywords = linkedSetOf<String>()

    for ((category, phrases) in CATEGORY_EXPLICIT_PHRASES) {
      val hits = findMatchedPhrases(fullText, phrases)
      if (hits.isNotEmpty()) {
        matchedCategories.add(category)
        matchedKeywords.addAll(hits.take(3))
      }
    }

    // Subject + advocacy-intent conjunction (never triggers on neutral academic subjects alone)
    if (!isAcademic && !isRefutation) {
      val hasAtheismSubject =
        normSubjects.any { s -> SUBJECT_ATHEISM_CUES.any { cue -> matchesTokenOrPhrase(s, cue) } } ||
          SUBJECT_ATHEISM_CUES.any { cue -> matchesTokenOrPhrase(normTitle, cue) }
      if (hasAtheismSubject) {
        val advocacyHits = findMatchedPhrases(fullText, ADVOCACY_INTENT_CUES)
        if (advocacyHits.isNotEmpty()) {
          matchedCategories.add(RestrictedContentCategory.ATHEISM_ADVOCACY)
          matchedKeywords.addAll(advocacyHits.take(2))
        }
      }
    }

    val enabledCategoryHits = matchedCategories.intersect(config.enabledCategories)
    val isFlagged = enabledCategoryHits.isNotEmpty() || matchedCustomTopics.isNotEmpty()

    if (matchedCategories.isNotEmpty() || matchedCustomTopics.isNotEmpty()) {
      val isOverridden = isFlagged && (bookId in config.approvedOverrideBookIds)
      return ContentClassificationResult(
        kind = ContentClassificationKind.EXPLICIT_RESTRICTED_ADVOCACY,
        matchedCategories = matchedCategories,
        matchedCustomTopics = matchedCustomTopics,
        matchedKeywords = matchedKeywords.toList(),
        isFlaggedByConfig = isFlagged,
        isOverridden = isOverridden,
        isEffectivelyRestricted = isFlagged && !isOverridden,
      )
    }

    // 4. Neutral academic research safeguard
    if (isAcademic) {
      return ContentClassificationResult(
        kind = ContentClassificationKind.NEUTRAL_ACADEMIC_RESEARCH,
        matchedKeywords = findMatchedPhrases(fullText, NEUTRAL_ACADEMIC_PHRASES).take(2),
      )
    }

    // 5. Insufficient / ambiguous metadata -> stay safe & unclassified
    return ContentClassificationResult(kind = ContentClassificationKind.UNCLASSIFIED)
  }

  private fun computeBaseClassification(
    title: String,
    subtitle: String,
    description: String,
    subjects: List<String>,
    publisher: String,
    providerName: String,
    providerId: String,
    language: String,
  ): BaseClassificationOutcome {
    val normTitle = normalizeText(title)
    val normSubtitle = normalizeText(subtitle)
    val normDesc = normalizeText(description)
    val normSubjects = subjects.map(::normalizeText).filter { it.isNotBlank() }
    val normPublisher = normalizeText(publisher)
    val normProvider = normalizeText("$providerName $providerId $language")

    val fullText =
      buildString {
        append(normTitle)
        if (normSubtitle.isNotEmpty()) append(' ').append(normSubtitle)
        if (normDesc.isNotEmpty()) append(' ').append(normDesc)
        if (normSubjects.isNotEmpty()) append(' ').append(normSubjects.joinToString(" "))
        if (normPublisher.isNotEmpty()) append(' ').append(normPublisher)
        if (normProvider.isNotEmpty()) append(' ').append(normProvider)
      }

    if (fullText.isBlank()) {
      return BaseClassificationOutcome(ContentClassificationKind.UNCLASSIFIED, emptySet(), emptyList())
    }

    val isRefutation = containsAnyPhrase(fullText, RELIGIOUS_REFUTATION_PHRASES)
    if (isRefutation) {
      return BaseClassificationOutcome(
        kind = ContentClassificationKind.RELIGIOUS_DISCUSSION_OR_REFUTATION,
        matchedCategories = emptySet(),
        matchedKeywords = findMatchedPhrases(fullText, RELIGIOUS_REFUTATION_PHRASES).take(3),
      )
    }

    val isAcademic =
      containsAnyPhrase(fullText, NEUTRAL_ACADEMIC_PHRASES) ||
        NEUTRAL_ACADEMIC_PUBLISHERS.any { pub -> normPublisher.contains(pub) }

    val matchedCategories = linkedSetOf<RestrictedContentCategory>()
    val matchedKeywords = linkedSetOf<String>()

    for ((category, phrases) in CATEGORY_EXPLICIT_PHRASES) {
      val hits = findMatchedPhrases(fullText, phrases)
      if (hits.isNotEmpty()) {
        matchedCategories.add(category)
        matchedKeywords.addAll(hits.take(3))
      }
    }

    if (!isAcademic) {
      val hasAtheismSubject =
        normSubjects.any { s -> SUBJECT_ATHEISM_CUES.any { cue -> matchesTokenOrPhrase(s, cue) } } ||
          SUBJECT_ATHEISM_CUES.any { cue -> matchesTokenOrPhrase(normTitle, cue) }
      if (hasAtheismSubject) {
        val advocacyHits = findMatchedPhrases(fullText, ADVOCACY_INTENT_CUES)
        if (advocacyHits.isNotEmpty()) {
          matchedCategories.add(RestrictedContentCategory.ATHEISM_ADVOCACY)
          matchedKeywords.addAll(advocacyHits.take(2))
        }
      }
    }

    if (matchedCategories.isNotEmpty()) {
      return BaseClassificationOutcome(
        kind = ContentClassificationKind.EXPLICIT_RESTRICTED_ADVOCACY,
        matchedCategories = matchedCategories,
        matchedKeywords = matchedKeywords.toList(),
      )
    }

    if (isAcademic) {
      return BaseClassificationOutcome(
        kind = ContentClassificationKind.NEUTRAL_ACADEMIC_RESEARCH,
        matchedCategories = emptySet(),
        matchedKeywords = findMatchedPhrases(fullText, NEUTRAL_ACADEMIC_PHRASES).take(2),
      )
    }

    return BaseClassificationOutcome(ContentClassificationKind.UNCLASSIFIED, emptySet(), emptyList())
  }

  private fun applyConfigToBaseClassification(
    base: BaseClassificationOutcome,
    bookId: String,
    config: IslamicContentFilterConfig,
  ): ContentClassificationResult =
    when (base.kind) {
      ContentClassificationKind.EXPLICIT_RESTRICTED_ADVOCACY -> {
        val isFlagged = base.matchedCategories.any { it in config.enabledCategories }
        val isOverridden = isFlagged && (bookId in config.approvedOverrideBookIds)
        ContentClassificationResult(
          kind = base.kind,
          matchedCategories = base.matchedCategories,
          matchedKeywords = base.matchedKeywords,
          isFlaggedByConfig = isFlagged,
          isOverridden = isOverridden,
          isEffectivelyRestricted = isFlagged && !isOverridden,
        )
      }
      else ->
        ContentClassificationResult(
          kind = base.kind,
          matchedCategories = base.matchedCategories,
          matchedKeywords = base.matchedKeywords,
        )
    }

  private fun matchesCustomTopic(
    fullNormalizedText: String,
    normalizedTopic: String,
  ): Boolean = matchesTokenOrPhrase(fullNormalizedText, normalizedTopic)

  private fun matchesTokenOrPhrase(
    text: String,
    term: String,
  ): Boolean {
    if (term.isBlank()) return false
    if (' ' in term || term.any { it.code >= 0x0600 }) {
      return text.contains(term)
    }
    var idx = text.indexOf(term)
    while (idx >= 0) {
      val beforeOk = idx == 0 || !text[idx - 1].isLetterOrDigit()
      val endIdx = idx + term.length
      val afterOk = endIdx >= text.length || !text[endIdx].isLetterOrDigit()
      if (beforeOk && afterOk) return true
      idx = text.indexOf(term, idx + 1)
    }
    return false
  }

  private fun containsAnyPhrase(
    text: String,
    phrases: List<String>,
  ): Boolean = phrases.any { text.contains(it) }

  private fun findMatchedPhrases(
    text: String,
    phrases: List<String>,
  ): List<String> = phrases.filter { text.contains(it) }

  internal fun normalizeText(raw: String): String {
    if (raw.isEmpty()) return ""
    var isAscii = true
    var hasNonWhitespace = false
    for (i in 0 until raw.length) {
      val c = raw[i]
      if (!c.isWhitespace()) hasNonWhitespace = true
      if (c.code >= 0x80) {
        isAscii = false
        if (hasNonWhitespace) break
      }
    }
    if (!hasNonWhitespace) return ""
    if (isAscii) {
      val sb = StringBuilder(raw.length)
      var pendingSpace = false
      for (i in 0 until raw.length) {
        val c = raw[i]
        if (c.isWhitespace()) {
          if (sb.isNotEmpty()) pendingSpace = true
        } else {
          if (pendingSpace) {
            sb.append(' ')
            pendingSpace = false
          }
          sb.append(c.lowercaseChar())
        }
      }
      return sb.toString()
    }
    val withoutArabicDiacritics = ARABIC_DIACRITICS_REGEX.replace(raw, "")
    val decomposed = Normalizer.normalize(withoutArabicDiacritics, Normalizer.Form.NFKD)
    val withoutMarks = COMBINING_MARKS_REGEX.replace(decomposed, "")
    val folded =
      buildString(withoutMarks.length) {
        for (ch in withoutMarks) {
          when (ch) {
            'أ', 'إ', 'آ', 'ٱ' -> append('ا')
            'ى' -> append('ي')
            'ة' -> append('ه')
            'ؤ' -> append('و')
            'ئ' -> append('ي')
            else -> append(ch.lowercaseChar())
          }
        }
      }
    return MULTI_SPACE_REGEX.replace(folded, " ").trim()
  }
}
