package com.example

import android.app.Application
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.style.BaselineShift
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.model.AvailabilityFilter
import com.example.core.model.BookFormat
import com.example.core.model.BookItem
import com.example.core.model.FormatFilter
import com.example.core.model.LanguageFilter
import com.example.core.model.LibraryCategory
import com.example.core.model.ProviderDescriptor
import com.example.core.model.ProviderStatusState
import com.example.core.model.ProviderTier
import com.example.core.model.SearchQuery
import com.example.core.model.SourceAccessType
import com.example.core.model.SourceFunctionalityStatus
import com.example.core.network.NetworkModule
import com.example.core.recommendation.HomeCategoryClassifier
import com.example.core.recommendation.HomeCategoryId
import com.example.core.search.QueryIntent
import com.example.core.search.QueryUnderstandingEngine
import com.example.core.search.SearchDomain
import com.example.data.local.AppDatabase
import com.example.data.local.DownloadedBookEntity
import com.example.data.local.OpdsServerConfig
import com.example.data.provider.BibMathProvider
import com.example.data.provider.DirectBookEntry
import com.example.data.provider.MathCatalogConfig
import com.example.data.provider.MathCatalogKind
import com.example.data.provider.MathCatalogProvider
import com.example.data.provider.OaiPmhProvider
import com.example.data.provider.OaiPmhSourceConfig
import com.example.data.provider.OpdsPremiumProvider
import com.example.data.provider.VerifiedSourceRegistry
import com.example.data.repository.BookSearchRepository
import com.example.data.repository.DownloadRepository
import com.example.reader.EpubParser
import com.example.reader.MathFormulaRenderer
import com.example.reader.PlainTextParser
import com.example.ui.screens.ReaderScreen
import com.example.ui.theme.AynoxLibraryTheme
import com.example.ui.viewmodel.ReaderViewModel
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BibMathAndMathExpansionTest {

  @get:Rule
  val composeRule = createComposeRule()

  private val moshi = NetworkModule.createMoshi()
  private val client =
    OkHttpClient.Builder()
      .connectTimeout(3, TimeUnit.SECONDS)
      .readTimeout(3, TimeUnit.SECONDS)
      .build()

  @Test
  fun `BibMathProvider loads 3513 entries across all 19 public sections with honest formats and excludes broken trans`() =
    runBlocking {
      BibMathProvider.clearCacheForTest()
      val catalog = BibMathProvider.loadOrBuildCatalog()
      assertEquals(3513, catalog.size)

      val expectedSections =
        setOf(
          "Collège",
          "Seconde",
          "Maths expertes",
          "Grand Oral",
          "Math Sup",
          "Math Spé",
          "CAPES",
          "Agrégation interne",
          "BTS",
          "Bibliothèque d'exercices",
          "Bibliothèque de problèmes",
          "Automatismes",
          "Dictionnaire de mathématiques",
          "Biographies de mathématiciens",
          "Formulaire de mathématiques",
          "Cryptographie",
          "Jeux et énigmes",
          "Mathématiques au quotidien",
          "Dossiers",
        )
      val actualSections = catalog.map { it.section }.toSet()
      assertEquals("All 19 public Bibm@th sections must be indexed", expectedSections, actualSections)

      assertFalse(
        "HTTP 500 /trans/ lexicon must not be present in indexed entries",
        catalog.any { "/trans/" in it.url },
      )
      assertFalse(
        "Authentication-only moncompte.php must not be indexed",
        catalog.any { "moncompte.php" in it.url },
      )

      val pdfEntries = catalog.filter { it.access == BibMathProvider.EntryAccessMode.PDF }
      val htmlEntries = catalog.filter { it.access == BibMathProvider.EntryAccessMode.HTML }
      val previewEntries = catalog.filter { it.access == BibMathProvider.EntryAccessMode.PREVIEW_ONLY }
      assertEquals(496, pdfEntries.size)
      assertEquals(2791, htmlEntries.size)
      assertEquals(226, previewEntries.size)

      pdfEntries.forEach { entry ->
        assertTrue("PDF entry ${entry.title} must expose .pdf assets", entry.pdfs.isNotEmpty() && entry.pdfs.all { ".pdf" in it.url.lowercase() })
        val item = entry.toBookItem()
        assertTrue(item.hasDownloadableFile)
        assertTrue(item.downloadOptions.all { it.format == BookFormat.PDF })
      }
      previewEntries.forEach { entry ->
        val item = entry.toBookItem()
        assertFalse("Interactive Automatismes quizzes must not fabricate downloads", item.hasDownloadableFile)
        assertNotNull(item.previewUrl)
      }

      val provider = BibMathProvider(client)
      val mpsiRes = provider.search(SearchQuery("Math Sup Analyse 1 suites", language = LanguageFilter.FRENCH))
      assertEquals(ProviderStatusState.ONLINE, mpsiRes.status.state)
      assertTrue(mpsiRes.items.isNotEmpty())
      assertTrue(mpsiRes.items.any { it.subtitle.orEmpty().contains("Math Sup") || it.title.contains("Suites", ignoreCase = true) })

      val pbsPdfRes = provider.search(SearchQuery("concours Mines", formatFilter = FormatFilter.PDF))
      assertTrue(pbsPdfRes.items.isNotEmpty())
      assertTrue(pbsPdfRes.items.all { item -> item.downloadOptions.any { it.format == BookFormat.PDF } })

      val dictRes = provider.search(SearchQuery("Bolzano", availabilityFilter = AvailabilityFilter.DOWNLOADABLE_ONLY))
      assertTrue(dictRes.items.isNotEmpty())
      assertTrue(dictRes.items.all { it.hasDownloadableFile })

      val quizOnlyRes = provider.search(SearchQuery("Automatismes", availabilityFilter = AvailabilityFilter.ONLINE_ONLY))
      assertTrue(quizOnlyRes.items.isNotEmpty())
      assertTrue(quizOnlyRes.items.all { !it.hasDownloadableFile && !it.previewUrl.isNullOrBlank() })

      // Language guard returns empty online result for Arabic-only filter
      val arFiltered = provider.search(SearchQuery("Analyse", language = LanguageFilter.ARABIC))
      assertTrue(arFiltered.items.isEmpty())
      assertEquals(ProviderStatusState.ONLINE, arFiltered.status.state)

      // Pagination check
      val page1 = provider.search(SearchQuery(" ", page = 1))
      val page2 = provider.search(SearchQuery(" ", page = 2))
      assertEquals(20, page1.items.size)
      assertEquals(20, page2.items.size)
      assertTrue(page1.hasMore)
      assertTrue((page1.items.map { it.id } intersect page2.items.map { it.id }.toSet()).isEmpty())
    }

  @Test
  fun `BibMathProvider parses live problems HTML and article detail HTML via MockWebServer`() =
    runBlocking {
      val server = MockWebServer()
      server.dispatcher =
        object : Dispatcher() {
          override fun dispatch(request: RecordedRequest): MockResponse {
            val path = request.path.orEmpty()
            return when {
              path.startsWith("/pbs/index.php") ->
                MockResponse().setResponseCode(200).setBody(
                  """
                  <html><body>
                  <article id="contenugauche">
                    <div class='probleme'>Probl&egrave;me 42 : R&eacute;duction d'endomorphismes
                      <a href='/concours/2024/mines_psi.pdf'>[&Eacute;nonc&eacute; PDF]</a>
                      <a href='corriges/mines_psi_cor.pdf'>[Corrig&eacute; PDF]</a>
                      <div class='complement'>Mines-Ponts PSI 2024 &times;</div>
                    </div>
                    <div class='probleme'>Probl&egrave;me sans PDF
                      <a href='/pbs/about.html'>Info</a>
                    </div>
                  </article>
                  </body></html>
                  """.trimIndent(),
                )
              path.startsWith("/dico/b/bolzano.html") ->
                MockResponse().setResponseCode(200).setBody(
                  """
                  <html><body>
                  <article id="contenugauche">
                    <div class='chemin'>Accueil &gt; Dictionnaire</div>
                    <div class='chemin'>S'identifier</div>
                    <h1>Th&eacute;or&egrave;me de Bolzano-Weierstrass</h1>
                    <p>Toute suite r&eacute;elle born&eacute;e admet une sous-suite convergente.</p>
                    <a href='/dico/s/suite.html'>Suite num&eacute;rique</a>
                  </article>
                  </body></html>
                  """.trimIndent(),
                )
              else -> MockResponse().setResponseCode(500)
            }
          }
        }
      server.start()
      try {
        val baseUrl = server.url("").toString().trimEnd('/')
        val provider = BibMathProvider(client, baseUrl = baseUrl)
        val liveProblems = provider.fetchLiveProblems("reduction")
        assertEquals(1, liveProblems.size)
        val item = liveProblems.single()
        assertTrue(item.title.contains("Réduction d'endomorphismes"))
        assertEquals(2, item.downloadOptions.size)
        assertTrue(item.downloadOptions.all { it.format == BookFormat.PDF })
        assertEquals("$baseUrl/concours/2024/mines_psi.pdf", item.downloadOptions[0].url)
        assertEquals("$baseUrl/pbs/corriges/mines_psi_cor.pdf", item.downloadOptions[1].url)

        val detail = provider.fetchArticleSummary("$baseUrl/dico/b/bolzano.html")
        assertNotNull(detail)
        assertEquals("Théorème de Bolzano-Weierstrass", detail!!.title)
        assertEquals(listOf("Accueil > Dictionnaire"), detail.breadcrumbs)
        assertTrue(detail.sectionLinks.any { it.second == "Suite numérique" })
      } finally {
        server.shutdown()
      }
    }

  @Test
  fun `EpubParser mathematical HTML reader extracts contenugauche preserves LaTeX inequalities formats tables and strips chrome`() {
    val html =
      """
      <!DOCTYPE html>
      <html lang="fr">
      <body>
        <header><nav>Menu principal Se connecter</nav></header>
        <article id="contenugauche">
          <div class="chemin">Accueil &gt; Math Sup &gt; Analyse</div>
          <span class="h1rater">Note moyenne</span>
          <div class="titrepartie">Chapitre 1 : Suites r&eacute;elles</div>
          <div class="theo">Th&eacute;or&egrave;me : Si ${'$'}0 < u_n < v_n${'$'} et ${'$'}u_n \to \ell${'$'}, alors ${'$'}v_n \ge 0${'$'}.</div>
          <p>Pour tout &epsilon; &gt; 0, on a \[ |u_n - \ell| < \varepsilon \].</p>
          <div class="titreexo">Exercice 1</div>
          <a class="lienexo" href="#">&Eacute;nonc&eacute;</a>
          <p>Soit ${'$'}${'$'}S_n = \sum_{k=1}^{n} \frac{1}{k^2}${'$'}${'$'}. Montrer que ${'$'}S_n < 2${'$'}.</p>
          <a class="lienexo" href="#">Indication / Corrig&eacute;</a>
          <p>Utiliser $\frac{1}{k^2} \le \frac{1}{k(k-1)}$.</p>
          <table>
            <tr><td>Fonction f(x)</td><td>D&eacute;riv&eacute;e f'(x)</td></tr>
            <tr><td>sin(x)</td><td>cos(x)</td></tr>
          </table>
        </article>
        <footer>Pied de page Bibm@th</footer>
      </body>
      </html>
      """.trimIndent()

    val paragraphs = EpubParser.extractParagraphsFromHtml(html)
    val joined = paragraphs.joinToString("\n") { it.text }

    assertFalse("Site navigation/footer chrome must be stripped", "Menu principal" in joined || "Pied de page" in joined || "Note moyenne" in joined)
    assertFalse("Breadcrumb chemin div must be stripped", "Accueil > Math Sup" in joined)

    assertTrue("Chapter heading must be recognized", paragraphs.any { it.isHeading && it.headingLevel == 2 && "Suites réelles" in it.text })
    assertTrue("Exercise heading must be recognized", paragraphs.any { it.isHeading && it.headingLevel == 3 && "Exercice 1" in it.text })
    assertTrue("Collapsed Enoncé/Corrigé subheadings must be preserved", paragraphs.any { it.isHeading && it.headingLevel == 4 && "Énoncé" in it.text })
    assertTrue("Theorem block must parse as quote", paragraphs.any { it.isQuote && "\$0 < u_n < v_n\$" in it.text })
    assertTrue("Inequality inside TeX $...$ must NOT be stripped as an HTML tag", "\$0 < u_n < v_n\$" in joined)
    assertTrue("Display math inequality \\[...\\] must be preserved", "\\[ |u_n - \\ell| < \\varepsilon \\]" in joined)
    assertTrue("Inline math inequality \$S_n < 2\$ must be preserved", "\$S_n < 2\$" in joined)
    assertTrue("Formulaire table rows must format with pipe separator", "sin(x) | cos(x)" in joined)
  }

  @Test
  fun `MathCatalogProvider parses all 6 mathematics source kinds handles cancellation and maps errors`() =
    runBlocking {
      MathCatalogProvider.clearSessionCache()
      val server = MockWebServer()
      server.dispatcher =
        object : Dispatcher() {
          override fun dispatch(request: RecordedRequest): MockResponse {
            val path = request.path.orEmpty()
            return when {
              path.startsWith("/oeis") ->
                MockResponse().setResponseCode(200).setBody(
                  """
                  [
                    {
                      "number": 45,
                      "name": "Fibonacci numbers: F(n) = F(n-1) + F(n-2)",
                      "data": "0,1,1,2,3,5,8,13,21,34,55",
                      "author": "_N. J. A. Sloane_",
                      "formula": ["F(n) = F(n-1) + F(n-2)"]
                    }
                  ]
                  """.trimIndent(),
                )
              path.startsWith("/culturemath.xml") ->
                MockResponse().setResponseCode(200).setBody(
                  """
                  <?xml version="1.0" encoding="UTF-8"?>
                  <rss version="2.0">
                    <channel>
                      <title>CultureMath</title>
                      <item>
                        <title>Courbes elliptiques et arithmétique</title>
                        <link>https://culturemath.ens.fr/thematiques/algebre/courbes-elliptiques</link>
                        <description>Dossier ENS Paris sur les courbes elliptiques.</description>
                      </item>
                    </channel>
                  </rss>
                  """.trimIndent(),
                )
              path.startsWith("/dlmf/") ->
                MockResponse().setResponseCode(200).setBody(
                  """
                  <html><body>
                    <a href="./1">Algebraic and Analytic Methods</a>
                    <a href="./5">Gamma Function</a>
                    <a href="./5.2">Definitions of Gamma(z)</a>
                  </body></html>
                  """.trimIndent(),
                )
              path.startsWith("/Classes/CalcI/CalcI.aspx") ->
                MockResponse().setResponseCode(200).setBody(
                  """
                  <html><body>
                    <a href="/Classes/CalcI/CalcI.aspx">Chapter overview</a>
                    <a href="/Classes/CalcI/ChainRule.aspx">Chain Rule   Differentiation of composite functions</a>
                    <a href="/Classes/CalcI/DefOfDerivative.aspx">Definition of the Derivative</a>
                  </body></html>
                  """.trimIndent(),
                )
              path.startsWith("/stacks") ->
                MockResponse().setResponseCode(200).setBody(
                  """
                  <html><body>
                    <a href="/tag/000P">Commutative Algebra</a>
                    <a href="/tag/01I7">Schemes and Sheaves</a>
                  </body></html>
                  """.trimIndent(),
                )
              path.startsWith("/pdf_index") ->
                MockResponse().setResponseCode(200).setBody(
                  """
                  <html><body>
                    <a href="LinearAlgebraDoneRight.pdf">Linear Algebra Done Right (4th ed.)</a>
                    <a href="debug-build.pdf">Debug PDF Ignore</a>
                  </body></html>
                  """.trimIndent(),
                )
              path.startsWith("/slow_cancel") ->
                MockResponse().setResponseCode(200).setBody("[]").setBodyDelay(5, TimeUnit.SECONDS)
              else -> MockResponse().setResponseCode(404)
            }
          }
        }
      server.start()
      try {
        fun desc(
          id: String,
          status: SourceFunctionalityStatus = SourceFunctionalityStatus.FULLY_FUNCTIONAL,
          formats: List<BookFormat> = listOf(BookFormat.HTML),
        ) =
          ProviderDescriptor(
            id = id,
            name = id,
            tier = ProviderTier.FREE,
            tagline = "Math test",
            supportedLanguages = listOf("en", "fr"),
            supportsIsbn = false,
            requiresAuth = false,
            authNote = "",
            primaryCategory = LibraryCategory.MATH_STATS,
            supportedFormats = formats,
            accessType = SourceAccessType.OPEN_ACCESS,
            functionalityStatus = status,
          )

        val oeisRes =
          MathCatalogProvider(
            client,
            MathCatalogConfig(desc("oeis_test", SourceFunctionalityStatus.SEARCH_ONLY), MathCatalogKind.OEIS_JSON, server.url("/oeis").toString(), "OEIS"),
          ).search(SearchQuery("Fibonacci"))
        assertEquals(1, oeisRes.items.size)
        assertTrue(oeisRes.items.single().title.startsWith("A000045"))
        assertFalse("OEIS must remain preview/search-only with no PDF", oeisRes.items.single().hasDownloadableFile)
        assertEquals("https://oeis.org/A000045", oeisRes.items.single().previewUrl)

        val cmRes =
          MathCatalogProvider(
            client,
            MathCatalogConfig(desc("culturemath_test"), MathCatalogKind.CULTUREMATH_RSS, server.url("/culturemath.xml").toString(), "ENS", defaultLanguage = "fr"),
          ).search(SearchQuery("elliptiques"))
        assertEquals(1, cmRes.items.size)
        assertEquals(BookFormat.HTML, cmRes.items.single().downloadOptions.single().format)

        val dlmfRes =
          MathCatalogProvider(
            client,
            MathCatalogConfig(desc("dlmf_test"), MathCatalogKind.DLMF_HTML_INDEX, server.url("/dlmf/").toString(), "NIST"),
          ).search(SearchQuery("Gamma"))
        assertEquals(2, dlmfRes.items.size)
        assertTrue(dlmfRes.items.any { it.title.contains("DLMF Chapter 5") })

        val paulsRes =
          MathCatalogProvider(
            client,
            MathCatalogConfig(
              desc("pauls_test"),
              MathCatalogKind.PAULS_MATH_NOTES,
              server.url("/").toString(),
              "Paul Dawkins",
              extraCoursePaths = listOf("/Classes/CalcI/CalcI.aspx"),
            ),
          ).search(SearchQuery("Chain Rule"))
        assertEquals(1, paulsRes.items.size)
        assertTrue(paulsRes.items.single().title.contains("Calculus I: Chain Rule"))

        val stacksRes =
          MathCatalogProvider(
            client,
            MathCatalogConfig(
              desc("stacks_test", formats = listOf(BookFormat.PDF, BookFormat.HTML)),
              MathCatalogKind.STACKS_PROJECT_INDEX,
              server.url("/stacks").toString(),
              "Stacks Project Authors",
              curatedEntries = listOf(DirectBookEntry("Stacks Complete Book (PDF)", "https://stacks.math.columbia.edu/download/book.pdf", BookFormat.PDF)),
            ),
          ).search(SearchQuery("Schemes"))
        assertTrue(stacksRes.items.isNotEmpty())
        assertTrue(stacksRes.items.first().title.contains("01I7"))

        val pdfIdxRes =
          MathCatalogProvider(
            client,
            MathCatalogConfig(
              desc("axler_test", formats = listOf(BookFormat.PDF)),
              MathCatalogKind.HTML_PDF_INDEX,
              server.url("/pdf_index").toString(),
              "Sheldon Axler",
            ),
          ).search(SearchQuery("Linear Algebra"))
        assertEquals(1, pdfIdxRes.items.size)
        assertEquals(BookFormat.PDF, pdfIdxRes.items.single().downloadOptions.single().format)
        assertFalse(pdfIdxRes.items.any { "debug" in it.title.lowercase() })

        // HTTP error status handling
        val errorRes =
          MathCatalogProvider(
            client,
            MathCatalogConfig(desc("err_test"), MathCatalogKind.HTML_PDF_INDEX, server.url("/missing_404").toString(), "Err"),
          ).search(SearchQuery("Algebra"))
        assertEquals(ProviderStatusState.ERROR, errorRes.status.state)

        // Cancellation propagation
        val slow =
          MathCatalogProvider(
            client,
            MathCatalogConfig(desc("slow_oeis"), MathCatalogKind.OEIS_JSON, server.url("/slow_cancel").toString(), "OEIS"),
          )
        val job = async { slow.search(SearchQuery("prime")) }
        delay(50)
        job.cancelAndJoin()
        var cancelled = false
        try {
          job.await()
        } catch (_: CancellationException) {
          cancelled = true
        }
        assertTrue(cancelled)
      } finally {
        server.shutdown()
        MathCatalogProvider.clearSessionCache()
      }
    }

  @Test
  fun `OaiPmhProvider restores Numdam direct PDF links without fabricating PDFs on non-Numdam HTML landing URLs`() {
    val provider =
      OaiPmhProvider(
        client = client,
        config =
          OaiPmhSourceConfig(
            descriptor =
              ProviderDescriptor(
                id = "numdam_oai",
                name = "Numdam • French Math Archive",
                tier = ProviderTier.FREE,
                tagline = "Numdam",
                supportedLanguages = listOf("fr", "en"),
                supportsIsbn = false,
                requiresAuth = false,
                authNote = "",
                primaryCategory = LibraryCategory.MATH_STATS,
              ),
            endpointUrl = "https://www.numdam.org/oai/",
          ),
      )

    val xml =
      """
      <?xml version="1.0" encoding="UTF-8"?>
      <OAI-PMH xmlns="http://www.openarchives.org/OAI/2.0/" xmlns:dc="http://purl.org/dc/elements/1.1/">
        <ListRecords>
          <record>
            <header><identifier>oai:numdam.org:AFST_1887_1_1_1_0</identifier></header>
            <metadata><oai_dc:dc xmlns:oai_dc="http://www.openarchives.org/OAI/2.0/oai_dc/">
              <dc:title>Mémoire sur l'analyse mathématique</dc:title>
              <dc:creator>Thomas Stieltjes</dc:creator>
              <dc:format>application/pdf</dc:format>
              <dc:identifier>https://www.numdam.org/item/AFST_1887_1_1_1_0/</dc:identifier>
            </oai_dc:dc></metadata>
          </record>
          <record>
            <header><identifier>oai:other:999</identifier></header>
            <metadata><oai_dc:dc xmlns:oai_dc="http://www.openarchives.org/OAI/2.0/oai_dc/">
              <dc:title>Landing Page Only Record</dc:title>
              <dc:format>application/pdf</dc:format>
              <dc:identifier>https://example.org/item/view.html</dc:identifier>
            </oai_dc:dc></metadata>
          </record>
        </ListRecords>
      </OAI-PMH>
      """.trimIndent()

    val items = provider.parseOaiDcPage(xml).items
    assertEquals(2, items.size)

    val numdamItem = items.first { it.title.contains("Stieltjes") || it.title.contains("Mémoire") }
    assertEquals(BookFormat.PDF, numdamItem.downloadOptions.single().format)
    assertEquals("https://www.numdam.org/item/AFST_1887_1_1_1_0.pdf", numdamItem.downloadOptions.single().url)
    assertEquals("https://www.numdam.org/item/AFST_1887_1_1_1_0/", numdamItem.previewUrl)

    val nonNumdam = items.first { it.title == "Landing Page Only Record" }
    assertTrue("Non-Numdam HTML landing URLs must not fabricate PDF downloads", nonNumdam.downloadOptions.isEmpty())
  }

  @Test
  fun `Registry QueryUnderstanding Classifier Router and Deduplication integrate all 14 new math sources plus Numdam`() =
    runBlocking {
      val allProviders =
        VerifiedSourceRegistry.createAllProviders(
          client = client,
          moshi = moshi,
          opdsPremiumProvider = OpdsPremiumProvider(client) { OpdsServerConfig() },
        )
      assertEquals(414, allProviders.size)

      val newMathIds =
        listOf(
          "bibmath_net",
          "oeis_sequences",
          "culturemath_ens",
          "dlmf_nist",
          "pauls_math_notes",
          "openlogic_project",
          "milne_math_notes",
          "axler_math_books",
          "boyd_stanford_math",
          "jirka_lebl_math",
          "discrete_math_open",
          "stitz_zeager_math",
          "stacks_project",
          "evan_chen_napkin",
        )
      val byId = allProviders.associateBy { it.descriptor.id }
      newMathIds.forEach { id ->
        assertTrue("Missing provider $id in VerifiedSourceRegistry", id in byId)
        val probeBook =
          BookItem(
            id = "${id}_sample",
            providerId = id,
            providerName = byId[id]!!.descriptor.name,
            tier = ProviderTier.FREE,
            title = "Course Reference",
            authors = listOf("Author"),
          )
        val cls = HomeCategoryClassifier.classifyBook(probeBook)
        assertTrue("$id must classify under HomeCategoryId.MATHEMATICS", HomeCategoryId.MATHEMATICS in cls.matchedTopics)
        assertTrue("$id must be marked academic", cls.isAcademicPopular)
      }

      val numdamDesc = byId.getValue("numdam_oai").descriptor
      assertEquals(SourceFunctionalityStatus.FULLY_FUNCTIONAL, numdamDesc.functionalityStatus)
      assertTrue(BookFormat.PDF in numdamDesc.supportedFormats)

      // QueryUnderstandingEngine coverage for French & English math courses
      QueryUnderstandingEngine.clearCaches()
      val qMpsi = QueryUnderstandingEngine.analyze(SearchQuery("Math Sup Analyse 1 exercices corriges"))
      assertEquals(SearchDomain.MATHEMATICS, qMpsi.domain)
      assertEquals("fr", qMpsi.detectedLanguageCode)
      assertEquals(QueryIntent.UNIVERSITY_COURSE, qMpsi.intent)

      val qDiffEq = QueryUnderstandingEngine.analyze(SearchQuery("Differential Equations ODE"))
      assertEquals(SearchDomain.MATHEMATICS, qDiffEq.domain)

      val qLogic = QueryUnderstandingEngine.analyze(SearchQuery("Mathematical Logic"))
      assertEquals(SearchDomain.MATHEMATICS, qLogic.domain)

      // Smart router stays within 5..8 cap and surfaces Bibm@th + Numdam for French Math Sup
      val frenchMathRouted =
        VerifiedSourceRegistry.selectRelevantProviders(
          allProviders,
          SearchQuery("Math Sup Analyse 1 exercices corrigés", libraryCategoryId = LibraryCategory.MATH_STATS.id, language = LanguageFilter.FRENCH),
        )
      assertTrue(frenchMathRouted.size in 5..8)
      val frenchIds = frenchMathRouted.map { it.descriptor.id }
      assertTrue("bibmath_net" in frenchIds)
      assertTrue("exo7_cours" in frenchIds || "numdam_oai" in frenchIds)

      val englishMathRouted =
        VerifiedSourceRegistry.selectRelevantProviders(
          allProviders,
          SearchQuery("Linear Algebra Convex Optimization", libraryCategoryId = LibraryCategory.MATH_STATS.id),
        )
      assertTrue(englishMathRouted.size in 5..8)

      // Repository deduplication & unique composite keys across overlapping math sources
      val app = ApplicationProvider.getApplicationContext<Application>()
      val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
      try {
        val dupServer = MockWebServer()
        dupServer.enqueue(
          MockResponse().setResponseCode(200).setBody(
            """<html><body><a href="book.pdf">Linear Algebra Done Right</a></body></html>""",
          ),
        )
        dupServer.enqueue(
          MockResponse().setResponseCode(200).setBody(
            """<html><body><a href="book.pdf">Linear Algebra Done Right</a></body></html>""",
          ),
        )
        dupServer.start()
        try {
          val descA =
            ProviderDescriptor(
              id = "axler_dup_a",
              name = "Axler Mirror A",
              tier = ProviderTier.FREE,
              tagline = "Math",
              supportedLanguages = listOf("en"),
              supportsIsbn = false,
              requiresAuth = false,
              authNote = "",
              primaryCategory = LibraryCategory.MATH_STATS,
            )
          val descB = descA.copy(id = "axler_dup_b", name = "Axler Mirror B")
          val pA = MathCatalogProvider(client, MathCatalogConfig(descA, MathCatalogKind.HTML_PDF_INDEX, dupServer.url("/").toString(), "Sheldon Axler"))
          val pB = MathCatalogProvider(client, MathCatalogConfig(descB, MathCatalogKind.HTML_PDF_INDEX, dupServer.url("/").toString(), "Sheldon Axler"))
          val repo = BookSearchRepository(listOf(pA, pB), db.libraryDao(), moshi)
          val result = repo.search(SearchQuery("Linear Algebra Done Right"), isOnline = true, forceRefresh = true)
          assertEquals("Overlapping normalized math titles must deduplicate cleanly", 1, result.books.size)
          assertTrue(result.books.single().id.isNotBlank())
        } finally {
          dupServer.shutdown()
        }
      } finally {
        db.close()
      }
    }

  @Test
  fun `BibMath end-to-end searches real topics opens HTML lesson and exercise with correction and renders formulas`(): Unit =
    runBlocking {
      BibMathProvider.clearCacheForTest()
      val catalog = BibMathProvider.loadOrBuildCatalog()
      assertEquals(3513, catalog.size)

      // 1. Verify entire catalog has valid titles, canonical URLs, no duplicates, and no fake PDFs
      val canonicalUrls = HashSet<String>(catalog.size)
      val generatedIds = HashSet<String>(catalog.size)
      catalog.forEach { entry ->
        val item = entry.toBookItem()
        assertTrue("Blank title for ${entry.url}", item.title.isNotBlank())
        val preview = item.previewUrl.orEmpty()
        assertTrue("Non-canonical preview URL: $preview", preview.startsWith("https://www.bibmath.net/"))
        assertFalse("Fragment left in URL: $preview", '#' in preview)
        assertTrue("Duplicate canonical URL in catalog: $preview", canonicalUrls.add(preview))
        assertTrue("Duplicate BookItem ID in catalog: ${item.id}", generatedIds.add(item.id))
        when (entry.access) {
          BibMathProvider.EntryAccessMode.PDF -> {
            assertTrue(item.downloadOptions.isNotEmpty())
            assertTrue(item.downloadOptions.all { it.format == BookFormat.PDF && ".pdf" in it.url.lowercase() })
          }
          BibMathProvider.EntryAccessMode.HTML -> {
            assertEquals(1, item.downloadOptions.size)
            assertEquals(BookFormat.HTML, item.downloadOptions.single().format)
            assertEquals("text/html", item.downloadOptions.single().mimeType)
          }
          BibMathProvider.EntryAccessMode.PREVIEW_ONLY -> {
            assertTrue(item.downloadOptions.isEmpty())
          }
        }
      }

      // 2. Real searches: Analyse, Algèbre, exercices corrigés
      val provider = BibMathProvider(client)
      for (term in listOf("Analyse", "Algèbre", "exercices corrigés")) {
        val res = provider.search(SearchQuery(term))
        assertEquals("Query '$term' must succeed online from bundled catalog", ProviderStatusState.ONLINE, res.status.state)
        assertTrue("Query '$term' must return results", res.items.isNotEmpty())
        assertEquals("Duplicate IDs returned for '$term'", res.items.size, res.items.distinctBy { it.id }.size)
        assertEquals("Duplicate URLs returned for '$term'", res.items.size, res.items.mapNotNull { it.previewUrl }.distinct().size)
        res.items.forEach { item ->
          assertTrue("Blank title in '$term'", item.title.isNotBlank())
          assertTrue("Non-canonical URL in '$term': ${item.previewUrl}", item.previewUrl.orEmpty().startsWith("https://www.bibmath.net/"))
          assertFalse("HTML/preview entry must not fabricate PDF in '$term'", item.downloadOptions.any { it.format == BookFormat.PDF && ".pdf" !in it.url.lowercase() })
        }
        println("BIBMATH_SEARCH query='$term' count=${res.status.resultCount} top='${res.items.first().title}' formats=${res.items.first().downloadOptions.map { it.format }}")
      }

      // 3. Verify mathematical formula rendering (inline, display, fractions, roots, sums, sub/superscripts, Greek, sets)
      val sampleFormula = "Soit \$\$S_n = \\sum_{k=1}^{n} \\frac{1}{k^2}\$\$ et \$\\forall x \\in \\mathbb{R},\\ |u_n - \\ell| < \\varepsilon\$ avec \\(\\sqrt{x^2 + 1} \\ge 1\\)."
      assertTrue(MathFormulaRenderer.containsMath(sampleFormula))
      val annotated = MathFormulaRenderer.formatToAnnotatedString(sampleFormula, 16f, Color.Black, Color.LightGray)
      val renderedPlain = annotated.text
      assertFalse("Raw \\frac must be formatted: $renderedPlain", "\\frac" in renderedPlain)
      assertFalse("Raw \\sum must be formatted: $renderedPlain", "\\sum" in renderedPlain)
      assertFalse("Raw \\varepsilon must be formatted: $renderedPlain", "\\varepsilon" in renderedPlain)
      assertFalse("Raw \$\$ must be stripped: $renderedPlain", "$$" in renderedPlain)
      assertTrue("Sum symbol expected in: $renderedPlain", "∑" in renderedPlain)
      assertTrue("Fraction slash expected in: $renderedPlain", "1/(k2)" in renderedPlain)
      assertTrue("Set ℝ and ∀ expected in: $renderedPlain", "∀ x ∈ ℝ" in renderedPlain)
      assertTrue("Limit symbols ℓ and ε expected in: $renderedPlain", "ℓ" in renderedPlain && "ε" in renderedPlain)
      assertTrue("Square root expected in: $renderedPlain", "√(x2 + 1) ≥ 1" in renderedPlain)
      assertTrue(
        "Superscript and subscript SpanStyles must be emitted",
        annotated.spanStyles.any { it.item.baselineShift == BaselineShift.Superscript } &&
          annotated.spanStyles.any { it.item.baselineShift == BaselineShift.Subscript },
      )

      // 4. Open a real HTML lesson AND an HTML exercise with correction through Download validation -> PlainTextParser -> ReaderViewModel -> ReaderScreen
      val app = ApplicationProvider.getApplicationContext<Application>()
      val container = (app as AynoxApplication).container
      val lessonItem = provider.search(SearchQuery("Math Sup Analyse Suites")).items.first { it.downloadOptions.any { opt -> opt.format == BookFormat.HTML } }
      val exoItem = provider.search(SearchQuery("exercices corrigés suites")).items.first { it.downloadOptions.any { opt -> opt.format == BookFormat.HTML } }

      val lessonHtml =
        """
        <!DOCTYPE html><html lang="fr"><body>
        <article id="contenugauche">
          <div class="chemin">Accueil &gt; Math Sup &gt; Analyse</div>
          <div class="titrepartie">Chapitre : ${lessonItem.title}</div>
          <div class="theo">Th&eacute;or&egrave;me : Si ${'$'}0 < u_n < v_n${'$'} et ${'$'}u_n \to \ell${'$'}, alors ${'$'}v_n \ge \ell${'$'}.</div>
          <p>On note \[\lim_{n \to +\infty} u_n = \ell\].</p>
        </article></body></html>
        """.trimIndent()
      val exoHtml =
        """
        <!DOCTYPE html><html lang="fr"><body>
        <article id="contenugauche">
          <div class="titreexo">${exoItem.title}</div>
          <a class="lienexo" href="#">&Eacute;nonc&eacute;</a>
          <p>Calculer ${'$'}\sum_{k=1}^{n} \frac{1}{k(k+1)}${'$'} pour tout ${'$'}n \in \mathbb{N}^*${'$'}.</p>
          <a class="lienexo" href="#">Indication / Corrig&eacute;</a>
          <p>Par t&eacute;lescopage, on obtient ${'$'}1 - \frac{1}{n+1}${'$'}.</p>
        </article></body></html>
        """.trimIndent()

      val lessonFile = File(app.cacheDir, "bibmath_test_lesson.html").apply { writeText(lessonHtml) }
      val exoFile = File(app.cacheDir, "bibmath_test_exo.html").apply { writeText(exoHtml) }
      try {
        DownloadRepository.validateDownloadedFile(lessonFile, BookFormat.HTML)
        DownloadRepository.validateDownloadedFile(exoFile, BookFormat.HTML)

        val lessonDoc = PlainTextParser.parse(lessonFile, isHtml = true, fallbackTitle = lessonItem.title)
        val exoDoc = PlainTextParser.parse(exoFile, isHtml = true, fallbackTitle = exoItem.title)
        assertTrue(lessonDoc.chapters.first().paragraphs.any { "Suites" in it.text || it.isQuote })
        val formattedLesson = lessonDoc.chapters.first().paragraphs.joinToString("\n") { MathFormulaRenderer.formatToPlainMath(it.text) }
        assertTrue("Lesson theorem must contain rendered inequality: $formattedLesson", "0 < u" in formattedLesson && "≥ ℓ" in formattedLesson)
        assertTrue(exoDoc.chapters.first().paragraphs.any { "Énoncé" in it.text })
        assertTrue(exoDoc.chapters.first().paragraphs.any { "Corrigé" in it.text })
        println("BIBMATH_READER lesson='${lessonItem.title}' preview='${lessonItem.previewUrl}' exo='${exoItem.title}' exoPreview='${exoItem.previewUrl}'")

        container.libraryDao.upsertDownloadedBook(
          DownloadedBookEntity(
            bookId = exoItem.id,
            title = exoItem.title,
            authors = exoItem.primaryAuthor,
            language = "fr",
            providerId = exoItem.providerId,
            providerName = exoItem.providerName,
            tier = exoItem.tier.name,
            format = BookFormat.HTML.name,
            localFilePath = exoFile.absolutePath,
            coverUrl = exoItem.coverUrl,
            fileSizeBytes = exoFile.length(),
            downloadedAt = System.currentTimeMillis(),
          ),
        )
        val readerVm = ReaderViewModel(bookId = exoItem.id, container = container)
        readerVm.setPagedMode(false)
        composeRule.setContent {
          AynoxLibraryTheme {
            ReaderScreen(
              viewModel = readerVm,
              onBack = {},
              onAskAiAboutBook = { _, _ -> },
              onOpenTranslationLanguages = {},
            )
          }
        }
        composeRule.waitUntil(5_000L) {
          !readerVm.uiState.value.isLoading &&
            readerVm.uiState.value.document != null &&
            !readerVm.settings.value.isPagedMode
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Énoncé", substring = true).assertExists()
        composeRule.onNodeWithText("Corrigé", substring = true).assertExists()
        // Formula rendered cleanly in ReaderScreen without raw LaTeX tokens
        composeRule.onNodeWithText("1/(k(k+1))", substring = true).assertExists()
        composeRule.onNodeWithText("n ∈ ℕ*", substring = true).assertExists()
        composeRule.onNodeWithText("1/(n+1)", substring = true).assertExists()
      } finally {
        lessonFile.delete()
        exoFile.delete()
        container.libraryDao.deleteDownloadedBook(exoItem.id)
      }
    }
}
