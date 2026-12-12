package com.example.data.provider

import com.example.core.model.BookDownloadOption
import com.example.core.model.BookItem
import com.example.core.model.LanguageFilter
import com.example.core.model.ProviderDescriptor
import com.example.core.model.ProviderSearchResult
import com.example.core.model.ProviderStatus
import com.example.core.model.ProviderStatusState
import com.example.core.model.ProviderTier
import com.example.core.model.SearchQuery
import com.example.core.network.NetworkErrorMapper
import com.example.core.network.executeCancellable
import com.example.core.network.executeWithRetry
import com.example.core.search.SearchRanker
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

enum class ExpansionRestKind {
  DSPACE7_SEARCH,
  CORE_AC_UK,
  ZBMATH_OPEN,
  NAKALA_FR,
  SRU_OAI_DC,
  OSF_COMMUNITY,
  HUGGINGFACE_PAPERS,
  PMLR_RSS,
  IETF_DATATRACKER,
  MIT_PRESS_RSS,
  GBIF_BIODIV,
  DRYAD_API,
  USGS_PUBS,
  CLINICALTRIALS,
  PUBCHEM,
  QURAN_GADING,
  QURAN_TAFSEER,
  HADITH_JSON_BOOK,
  MP3QURAN_TAFSIR,
  QURAN_SIMPLE_JSON,
  WP_JSON_POSTS,
  WELLCOME_V2,
  OERSI_ELASTIC,
  THOTH_GRAPHQL,
  LIBRIS_XSEARCH,
  QURAN_FAWAZ_EDITIONS,
  EQURAN_V2,
  HISN_MUSLIM_JSON,
  UGENT_BIBLIO_JSON,
}

data class ExpansionRestConfig(
  val descriptor: ProviderDescriptor,
  val kind: ExpansionRestKind,
  val endpointUrl: String,
  val defaultSubject: String = "Open Access",
  val defaultLanguage: String = "en",
  val extraParam: String = "",
  val secondaryParam: String = "",
  val resolveDspace7Bitstreams: Boolean = false,
)

/**
 * Modular adapter for verified expansion catalogs across DSpace 7 university repositories,
 * CORE, zbMATH, NAKALA, SRU national libraries, OSF subject archives, IETF, USGS, NIH, and Quran Tafsir.
 */
class ExpansionRestProvider(
  private val client: OkHttpClient,
  private val config: ExpansionRestConfig,
) : BookProvider {

  override val descriptor: ProviderDescriptor = config.descriptor

  override suspend fun search(query: SearchQuery): ProviderSearchResult {
    val startMs = System.currentTimeMillis()
    if (query.tierScope == ProviderTier.PREMIUM) {
      return ProviderSearchResult(
        providerId = descriptor.id,
        providerName = descriptor.name,
        tier = descriptor.tier,
        items = emptyList(),
        status = ProviderStatus(descriptor.id, descriptor.name, descriptor.tier, ProviderStatusState.ONLINE, "Free open repository"),
      )
    }
    if (query.language != LanguageFilter.ALL &&
      descriptor.supportedLanguages.isNotEmpty() &&
      query.language.code !in descriptor.supportedLanguages
    ) {
      return ProviderSearchResult(
        providerId = descriptor.id,
        providerName = descriptor.name,
        tier = descriptor.tier,
        items = emptyList(),
        status = ProviderStatus(descriptor.id, descriptor.name, descriptor.tier, ProviderStatusState.ONLINE, "Filtered by language"),
      )
    }

    return try {
      val cleanQ = query.query.trim().ifBlank { descriptor.primaryCategory.defaultQuery }
      val allMatched =
        executeWithRetry(descriptor.name, maxAttempts = 2) {
          withContext(Dispatchers.IO) {
            dispatchSearch(cleanQ, query)
          }
        }
      val pageSize = 20
      val isLocallyPaged =
        config.kind in
          setOf(
            ExpansionRestKind.HUGGINGFACE_PAPERS,
            ExpansionRestKind.PMLR_RSS,
            ExpansionRestKind.MIT_PRESS_RSS,
            ExpansionRestKind.QURAN_GADING,
            ExpansionRestKind.QURAN_TAFSEER,
            ExpansionRestKind.HADITH_JSON_BOOK,
            ExpansionRestKind.MP3QURAN_TAFSIR,
            ExpansionRestKind.QURAN_SIMPLE_JSON,
            ExpansionRestKind.QURAN_FAWAZ_EDITIONS,
            ExpansionRestKind.EQURAN_V2,
            ExpansionRestKind.HISN_MUSLIM_JSON,
          )
      val pagedItems =
        if (isLocallyPaged) {
          val offset = ((query.page - 1).coerceAtLeast(0)) * pageSize
          if (offset >= allMatched.size) emptyList()
          else allMatched.subList(offset, (offset + pageSize).coerceAtMost(allMatched.size))
        } else {
          allMatched.take(pageSize)
        }
      val hasMore =
        if (isLocallyPaged) {
          val offset = ((query.page - 1).coerceAtLeast(0)) * pageSize
          offset + pagedItems.size < allMatched.size
        } else {
          allMatched.size >= 15
        }
      val elapsed = System.currentTimeMillis() - startMs
      ProviderSearchResult(
        providerId = descriptor.id,
        providerName = descriptor.name,
        tier = descriptor.tier,
        items = pagedItems,
        hasMore = hasMore,
        status =
          ProviderStatus(
            providerId = descriptor.id,
            providerName = descriptor.name,
            tier = descriptor.tier,
            state = ProviderStatusState.ONLINE,
            message = "${allMatched.size} items (${elapsed}ms)",
            resultCount = allMatched.size,
            latencyMs = elapsed,
          ),
      )
    } catch (c: CancellationException) {
      throw c
    } catch (t: Throwable) {
      val failure = NetworkErrorMapper.map(t, descriptor.name)
      ProviderSearchResult(
        providerId = descriptor.id,
        providerName = descriptor.name,
        tier = descriptor.tier,
        items = emptyList(),
        status =
          ProviderStatus(
            providerId = descriptor.id,
            providerName = descriptor.name,
            tier = descriptor.tier,
            state =
              when {
                failure.isRateLimit -> ProviderStatusState.RATE_LIMITED
                failure.isOfflineOrDns -> ProviderStatusState.OFFLINE
                else -> ProviderStatusState.ERROR
              },
            message = failure.userMessage,
            latencyMs = System.currentTimeMillis() - startMs,
          ),
      )
    }
  }

  override suspend fun resolveDownloadOption(
    book: BookItem,
    option: BookDownloadOption,
  ): BookDownloadOption {
    if (config.kind == ExpansionRestKind.DSPACE7_SEARCH && config.resolveDspace7Bitstreams) {
      return Dspace7BitstreamResolver.resolveDownloadOption(
        client = client,
        baseHostUrl = config.endpointUrl,
        providerName = descriptor.name,
        book = book,
        option = option,
      )
    }
    if (config.kind != ExpansionRestKind.OSF_COMMUNITY) return option
    return withContext(Dispatchers.IO) {
      val req =
        Request.Builder()
          .url(option.url)
          .header("Range", "bytes=0-1023")
          .header("Accept", "application/pdf, application/epub+zip, */*;q=0.5")
          .get()
          .build()
      client.newCall(req).executeCancellable { res ->
        if (!res.isSuccessful) {
          throw IllegalStateException("${descriptor.name} returned HTTP ${res.code}. Open the official source page instead.")
        }
        val contentType = res.header("Content-Type")?.lowercase().orEmpty()
        val disposition = res.header("Content-Disposition")?.lowercase().orEmpty()
        val rawBytes =
          res.body?.byteStream()?.use { inp ->
            val buf = ByteArray(1024)
            var total = 0
            while (total < buf.size) {
              val n = inp.read(buf, total, buf.size - total)
              if (n <= 0) break
              total += n
            }
            buf.copyOf(total)
          } ?: ByteArray(0)
        AcademicRestProvider.validateResolvedMagicBytes(descriptor.name, option, contentType, disposition, rawBytes)
        val finalUrl = res.request.url.toString()
        if (finalUrl.startsWith("http")) option.copy(url = finalUrl) else option
      }
    }
  }

  private suspend fun dispatchSearch(cleanQ: String, query: SearchQuery): List<BookItem> =
    when (config.kind) {
      ExpansionRestKind.DSPACE7_SEARCH -> {
        val page0 = (query.page - 1).coerceAtLeast(0)
        val url =
          Dspace7BitstreamResolver.buildSearchUrl(
            baseHostUrl = config.endpointUrl,
            cleanQuery = cleanQ,
            page0 = page0,
            resolveBitstreams = config.resolveDspace7Bitstreams,
          )
        val raw = httpGet(url.toString())
        if (config.resolveDspace7Bitstreams) {
          Dspace7BitstreamResolver.resolveAndParseSearchResponse(
            raw = raw,
            client = client,
            descriptor = descriptor,
            baseHostUrl = config.endpointUrl,
            defaultSubject = config.defaultSubject,
            defaultLanguage = config.defaultLanguage,
          )
        } else {
          ExpansionJsonParsers.parseDspace7Search(raw, descriptor, config.endpointUrl, config.defaultSubject, config.defaultLanguage)
        }
      }
      ExpansionRestKind.CORE_AC_UK -> {
        val offset = ((query.page - 1).coerceAtLeast(0)) * 15
        val url =
          config.endpointUrl.toHttpUrl().newBuilder()
            .addQueryParameter("q", cleanQ)
            .addQueryParameter("limit", "15")
            .addQueryParameter("offset", offset.toString())
            .build()
        ExpansionJsonParsers.parseCoreAcUk(httpGet(url.toString()), descriptor)
      }
      ExpansionRestKind.ZBMATH_OPEN -> {
        val page0 = (query.page - 1).coerceAtLeast(0)
        val url =
          config.endpointUrl.toHttpUrl().newBuilder()
            .addQueryParameter("search_string", cleanQ)
            .addQueryParameter("page", page0.toString())
            .addQueryParameter("results_per_page", "15")
            .build()
        ExpansionJsonParsers.parseZbmath(httpGet(url.toString()), descriptor)
      }
      ExpansionRestKind.NAKALA_FR -> {
        val url =
          config.endpointUrl.toHttpUrl().newBuilder()
            .addQueryParameter("q", cleanQ)
            .addQueryParameter("size", "15")
            .addQueryParameter("page", query.page.coerceAtLeast(1).toString())
            .build()
        ExpansionJsonParsers.parseNakala(httpGet(url.toString()), descriptor)
      }
      ExpansionRestKind.SRU_OAI_DC -> {
        val cql = if (config.extraParam.isNotBlank()) "${config.extraParam}$cleanQ" else cleanQ
        val schema = config.secondaryParam.ifBlank { "oai_dc" }
        val url =
          config.endpointUrl.toHttpUrl().newBuilder()
            .addQueryParameter("version", "1.1")
            .addQueryParameter("operation", "searchRetrieve")
            .addQueryParameter("query", cql)
            .addQueryParameter("maximumRecords", "15")
            .addQueryParameter("recordSchema", schema)
            .build()
        ExpansionXmlParsers.parseSruDublinCore(httpGet(url.toString()), descriptor, config.defaultSubject, config.defaultLanguage)
      }
      ExpansionRestKind.OSF_COMMUNITY -> {
        val provider = config.extraParam.ifBlank { "psyarxiv" }
        val filteredUrl =
          config.endpointUrl.toHttpUrl().newBuilder()
            .addQueryParameter("filter[provider]", provider)
            .addQueryParameter("filter[title]", cleanQ)
            .addQueryParameter("page[size]", "15")
            .addQueryParameter("page", query.page.coerceAtLeast(1).toString())
            .build()
        val direct = ExpansionJsonParsers.parseOsfCommunity(httpGet(filteredUrl.toString()), descriptor, config.defaultLanguage)
        if (direct.isNotEmpty()) direct
        else {
          val fallback =
            sessionCache["${descriptor.id}_recent"] ?: run {
              val url =
                config.endpointUrl.toHttpUrl().newBuilder()
                  .addQueryParameter("filter[provider]", provider)
                  .addQueryParameter("page[size]", "25")
                  .build()
              ExpansionJsonParsers.parseOsfCommunity(httpGet(url.toString()), descriptor, config.defaultLanguage)
            }.also { if (it.isNotEmpty()) sessionCache["${descriptor.id}_recent"] = it }
          localFilter(fallback, cleanQ)
        }
      }
      ExpansionRestKind.HUGGINGFACE_PAPERS -> {
        val all =
          sessionCache[descriptor.id]
            ?: ExpansionJsonParsers.parseHuggingFacePapers(httpGet(config.endpointUrl), descriptor)
              .also { if (it.isNotEmpty()) sessionCache[descriptor.id] = it }
        localFilter(all, cleanQ)
      }
      ExpansionRestKind.PMLR_RSS, ExpansionRestKind.MIT_PRESS_RSS -> {
        val all =
          sessionCache[descriptor.id]
            ?: ExpansionXmlParsers.parseRssCatalog(httpGet(config.endpointUrl), descriptor, config.defaultSubject, config.defaultLanguage)
              .also { if (it.isNotEmpty()) sessionCache[descriptor.id] = it }
        localFilter(all, cleanQ)
      }
      ExpansionRestKind.IETF_DATATRACKER -> {
        val url =
          config.endpointUrl.toHttpUrl().newBuilder()
            .addQueryParameter("format", "json")
            .addQueryParameter("type", "rfc")
            .addQueryParameter("title__icontains", cleanQ)
            .addQueryParameter("limit", "15")
            .build()
        ExpansionJsonParsers.parseIetfDatatracker(httpGet(url.toString()), descriptor)
      }
      ExpansionRestKind.GBIF_BIODIV -> {
        val offset = ((query.page - 1).coerceAtLeast(0)) * 15
        val url =
          config.endpointUrl.toHttpUrl().newBuilder()
            .addQueryParameter("q", cleanQ)
            .addQueryParameter("limit", "15")
            .addQueryParameter("offset", offset.toString())
            .build()
        ExpansionJsonParsers.parseGbif(httpGet(url.toString()), descriptor)
      }
      ExpansionRestKind.DRYAD_API -> {
        val url =
          config.endpointUrl.toHttpUrl().newBuilder()
            .addQueryParameter("q", cleanQ)
            .addQueryParameter("per_page", "15")
            .addQueryParameter("page", query.page.coerceAtLeast(1).toString())
            .build()
        ExpansionJsonParsers.parseDryad(httpGet(url.toString()), descriptor)
      }
      ExpansionRestKind.USGS_PUBS -> {
        val url =
          config.endpointUrl.toHttpUrl().newBuilder()
            .addQueryParameter("q", cleanQ)
            .addQueryParameter("page_size", "15")
            .build()
        ExpansionJsonParsers.parseUsgsPubs(httpGet(url.toString()), descriptor)
      }
      ExpansionRestKind.CLINICALTRIALS -> {
        val url =
          config.endpointUrl.toHttpUrl().newBuilder()
            .addQueryParameter("query.term", cleanQ)
            .addQueryParameter("pageSize", "15")
            .build()
        ExpansionJsonParsers.parseClinicalTrials(httpGet(url.toString()), descriptor)
      }
      ExpansionRestKind.PUBCHEM -> {
        val term = cleanQ.split(' ').firstOrNull()?.takeIf { it.isNotBlank() } ?: "water"
        val encoded = URLEncoder.encode(term, "UTF-8").replace("+", "%20")
        val url = "${config.endpointUrl.trimEnd('/')}/$encoded/property/Title,MolecularFormula,MolecularWeight/JSON"
        try {
          ExpansionJsonParsers.parsePubchem(httpGet(url), descriptor)
        } catch (c: CancellationException) {
          throw c
        } catch (_: Throwable) {
          emptyList()
        }
      }
      ExpansionRestKind.QURAN_GADING -> {
        val all =
          sessionCache[descriptor.id]
            ?: ExpansionJsonParsers.parseQuranGading(httpGet(config.endpointUrl), descriptor)
              .also { if (it.isNotEmpty()) sessionCache[descriptor.id] = it }
        localFilter(all, cleanQ)
      }
      ExpansionRestKind.QURAN_TAFSEER -> {
        val all =
          sessionCache[descriptor.id]
            ?: ExpansionJsonParsers.parseQuranTafseerEditions(httpGet(config.endpointUrl), descriptor)
              .also { if (it.isNotEmpty()) sessionCache[descriptor.id] = it }
        localFilter(all, cleanQ)
      }
      ExpansionRestKind.HADITH_JSON_BOOK -> {
        val all =
          sessionCache[descriptor.id]
            ?: ExpansionJsonParsers.parseHadithJsonBook(httpGet(config.endpointUrl), descriptor)
              .also { if (it.isNotEmpty()) sessionCache[descriptor.id] = it }
        localFilter(all, cleanQ)
      }
      ExpansionRestKind.MP3QURAN_TAFSIR -> {
        val all =
          sessionCache[descriptor.id]
            ?: ExpansionJsonParsers.parseMp3QuranTafsir(httpGet(config.endpointUrl), descriptor)
              .also { if (it.isNotEmpty()) sessionCache[descriptor.id] = it }
        localFilter(all, cleanQ)
      }
      ExpansionRestKind.QURAN_SIMPLE_JSON -> {
        val all =
          sessionCache[descriptor.id]
            ?: ExpansionJsonParsers.parseQuranSimpleJson(httpGet(config.endpointUrl), descriptor)
              .also { if (it.isNotEmpty()) sessionCache[descriptor.id] = it }
        localFilter(all, cleanQ)
      }
      ExpansionRestKind.WP_JSON_POSTS -> {
        val url =
          config.endpointUrl.toHttpUrl().newBuilder()
            .addQueryParameter("search", cleanQ)
            .addQueryParameter("per_page", "15")
            .addQueryParameter("page", query.page.coerceAtLeast(1).toString())
            .addQueryParameter("_embed", "1")
            .build()
        ExpansionJsonParsers.parseWpJsonPosts(httpGet(url.toString()), descriptor, config.defaultSubject, config.defaultLanguage)
      }
      ExpansionRestKind.WELLCOME_V2 -> {
        val url =
          config.endpointUrl.toHttpUrl().newBuilder()
            .addQueryParameter("query", cleanQ)
            .addQueryParameter("page", query.page.coerceAtLeast(1).toString())
            .addQueryParameter("pageSize", "15")
            .addQueryParameter("include", "subjects,contributors,items")
            .build()
        ExpansionJsonParsers.parseWellcomeWorks(httpGet(url.toString()), descriptor)
      }
      ExpansionRestKind.OERSI_ELASTIC -> {
        val offset = ((query.page - 1).coerceAtLeast(0)) * 15
        val payload =
          JSONObject()
            .put("size", 15)
            .put("from", offset)
            .put(
              "_source",
              JSONArray(listOf("id", "name", "description", "creator", "inLanguage", "learningResourceType", "image", "keywords", "encoding")),
            )
            .put(
              "query",
              JSONObject().put(
                "multi_match",
                JSONObject()
                  .put("query", cleanQ)
                  .put("fields", JSONArray(listOf("name^3", "description", "keywords"))),
              ),
            )
        ExpansionJsonParsers.parseOersiSearch(
          httpPostJson(
            url = config.endpointUrl,
            jsonBody = payload.toString(),
            userAgent = "AYNOX-Library/1.0 (Android Open Education Reader)",
          ),
          descriptor,
        )
      }
      ExpansionRestKind.THOTH_GRAPHQL -> {
        val offset = ((query.page - 1).coerceAtLeast(0)) * 15
        val safeFilter = cleanQ.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ")
        val gqlQuery =
          """{ books(limit: 15, offset: $offset, order: { field: PUBLICATION_DATE, direction: DESC }, filter: "$safeFilter") { workId doi coverUrl landingPage titles { fullTitle } contributions { fullName contributionType } publications { publicationType isbn } } }"""
        val payload = JSONObject().put("query", gqlQuery)
        ExpansionJsonParsers.parseThothGraphql(
          httpPostJson(url = config.endpointUrl, jsonBody = payload.toString()),
          descriptor,
        )
      }
      ExpansionRestKind.LIBRIS_XSEARCH -> {
        val startIdx = ((query.page - 1).coerceAtLeast(0)) * 15 + 1
        val url =
          config.endpointUrl.toHttpUrl().newBuilder()
            .addQueryParameter("query", cleanQ)
            .addQueryParameter("format", "json")
            .addQueryParameter("n", "15")
            .addQueryParameter("start", startIdx.toString())
            .build()
        ExpansionJsonParsers.parseLibrisXsearch(httpGet(url.toString()), descriptor)
      }
      ExpansionRestKind.QURAN_FAWAZ_EDITIONS -> {
        val all =
          sessionCache[descriptor.id]
            ?: ExpansionJsonParsers.parseQuranFawazEditions(httpGet(config.endpointUrl), descriptor)
              .also { if (it.isNotEmpty()) sessionCache[descriptor.id] = it }
        localFilter(all, cleanQ)
      }
      ExpansionRestKind.EQURAN_V2 -> {
        val all =
          sessionCache[descriptor.id]
            ?: ExpansionJsonParsers.parseEquranV2(httpGet(config.endpointUrl), descriptor)
              .also { if (it.isNotEmpty()) sessionCache[descriptor.id] = it }
        localFilter(all, cleanQ)
      }
      ExpansionRestKind.HISN_MUSLIM_JSON -> {
        val all =
          sessionCache[descriptor.id]
            ?: ExpansionJsonParsers.parseHisnMuslimChapters(httpGet(config.endpointUrl), descriptor)
              .also { if (it.isNotEmpty()) sessionCache[descriptor.id] = it }
        localFilter(all, cleanQ, maxItems = Int.MAX_VALUE)
      }
      ExpansionRestKind.UGENT_BIBLIO_JSON -> {
        val start = ((query.page - 1).coerceAtLeast(0)) * 15
        val url =
          config.endpointUrl.toHttpUrl().newBuilder()
            .addQueryParameter("q", cleanQ)
            .addQueryParameter("format", "json")
            .addQueryParameter("limit", "15")
            .addQueryParameter("start", start.toString())
            .build()
        ExpansionJsonParsers.parseUgentBiblioJson(httpGet(url.toString()), descriptor)
      }
    }

  private fun localFilter(items: List<BookItem>, cleanQ: String, maxItems: Int = 25): List<BookItem> =
    SearchRanker.filterCatalogItems(items = items, query = SearchQuery(query = cleanQ), maxItems = maxItems)

  private suspend fun httpGet(url: String): String {
    val req =
      Request.Builder()
        .url(url)
        .header("Accept", "application/json, application/xml, text/xml, application/rss+xml, */*")
        .get()
        .build()
    return client.newCall(req).executeCancellable { res ->
      if (!res.isSuccessful) throw NetworkErrorMapper.fromHttpCode(res.code, descriptor.name)
      res.body?.string().orEmpty().trimStart('\uFEFF')
    }
  }

  private suspend fun httpPostJson(
    url: String,
    jsonBody: String,
    userAgent: String? = null,
  ): String {
    val builder =
      Request.Builder()
        .url(url)
        .header("Accept", "application/json, */*")
        .header("Content-Type", "application/json")
        .post(jsonBody.toRequestBody("application/json; charset=utf-8".toMediaType()))
    if (!userAgent.isNullOrBlank()) {
      builder.header("User-Agent", userAgent)
    }
    return client.newCall(builder.build()).executeCancellable { res ->
      if (!res.isSuccessful) throw NetworkErrorMapper.fromHttpCode(res.code, descriptor.name)
      res.body?.string().orEmpty()
    }
  }

  companion object {
    private val sessionCache = ConcurrentHashMap<String, List<BookItem>>()

    fun clearSessionCache() {
      sessionCache.clear()
    }
  }
}
