package com.example.data.provider

import com.example.core.model.BookFormat
import com.example.core.model.LibraryCategory.ACADEMIC_RESEARCH
import com.example.core.model.LibraryCategory.CS_PROGRAMMING
import com.example.core.model.LibraryCategory.ENGLISH_LIBRARIES
import com.example.core.model.LibraryCategory.FRENCH_LIBRARIES
import com.example.core.model.LibraryCategory.MATH_STATS
import com.example.core.model.LibraryCategory.OPEN_TEXTBOOKS
import com.example.core.model.LibraryCategory.SCIENCE_ENGINEERING
import com.example.core.model.ProviderDescriptor
import com.example.core.model.ProviderTier
import com.example.core.model.SourceAccessType
import com.example.core.model.SourceFunctionalityStatus
import okhttp3.OkHttpClient

/**
 * Verified mathematics expansion catalog registering Bibm@th (`bibmath_net`) plus
 * 13 live-verified, non-duplicate mathematics repositories across algebra, real/complex analysis,
 * calculus, linear algebra, differential equations, discrete mathematics, mathematical logic,
 * convex optimization, special functions, integer sequences, and graduate mathematics.
 */
object VerifiedSourcesMathCatalog {

  fun createMathExpansionProviders(client: OkHttpClient): List<BookProvider> =
    listOf(
      // 1. Complete Bibm@th knowledge portal (19 public sections, 3,513 indexed items + live /pbs/ fallback)
      BibMathProvider(client),

      // 2. OEIS Foundation — On-Line Encyclopedia of Integer Sequences (live JSON API)
      MathCatalogProvider(
        client = client,
        config =
          MathCatalogConfig(
            descriptor =
              ProviderDescriptor(
                id = "oeis_sequences",
                name = "OEIS • Integer Sequences",
                tier = ProviderTier.FREE,
                tagline = "Live searchable encyclopedia of 370,000+ integer sequences, formulas & references",
                supportedLanguages = listOf("en"),
                supportsIsbn = false,
                requiresAuth = false,
                authNote = "No authentication required (OEIS JSON API)",
                primaryCategory = MATH_STATS,
                categories = setOf(MATH_STATS, CS_PROGRAMMING, ACADEMIC_RESEARCH),
                supportedFormats = listOf(BookFormat.HTML),
                accessType = SourceAccessType.OPEN_ACCESS,
                functionalityStatus = SourceFunctionalityStatus.SEARCH_ONLY,
                officialUrl = "https://oeis.org",
                adapterType = "MathCatalogProvider",
              ),
            kind = MathCatalogKind.OEIS_JSON,
            endpointUrl = "https://oeis.org/search",
            authorLabel = "OEIS Foundation",
            defaultSubject = "Number Theory & Sequences",
            defaultLanguage = "en",
          ),
      ),

      // 3. CultureMath ENS Paris / Éduscol (French mathematics culture, geometry & didactics RSS)
      MathCatalogProvider(
        client = client,
        config =
          MathCatalogConfig(
            descriptor =
              ProviderDescriptor(
                id = "culturemath_ens",
                name = "CultureMath • ENS Paris (FR)",
                tier = ProviderTier.FREE,
                tagline = "Ressources scientifiques, exposés et dossiers mathématiques de l'ENS Paris",
                supportedLanguages = listOf("fr"),
                supportsIsbn = false,
                requiresAuth = false,
                authNote = "No authentication required (RSS + HTML)",
                primaryCategory = MATH_STATS,
                categories = setOf(MATH_STATS, FRENCH_LIBRARIES, OPEN_TEXTBOOKS),
                supportedFormats = listOf(BookFormat.HTML),
                accessType = SourceAccessType.OPEN_ACCESS,
                functionalityStatus = SourceFunctionalityStatus.FULLY_FUNCTIONAL,
                officialUrl = "https://culturemath.ens.fr",
                adapterType = "MathCatalogProvider",
              ),
            kind = MathCatalogKind.CULTUREMATH_RSS,
            endpointUrl = "https://culturemath.ens.fr/rss.xml",
            authorLabel = "CultureMath (ENS-PSL)",
            defaultSubject = "Mathématiques",
            defaultLanguage = "fr",
          ),
      ),

      // 4. NIST Digital Library of Mathematical Functions (DLMF)
      MathCatalogProvider(
        client = client,
        config =
          MathCatalogConfig(
            descriptor =
              ProviderDescriptor(
                id = "dlmf_nist",
                name = "NIST DLMF • Mathematical Functions",
                tier = ProviderTier.FREE,
                tagline = "Authoritative reference for special functions, series, integrals & asymptotics",
                supportedLanguages = listOf("en"),
                supportsIsbn = false,
                requiresAuth = false,
                authNote = "No authentication required (Public Domain NIST)",
                primaryCategory = MATH_STATS,
                categories = setOf(MATH_STATS, SCIENCE_ENGINEERING, OPEN_TEXTBOOKS, ACADEMIC_RESEARCH),
                supportedFormats = listOf(BookFormat.HTML),
                accessType = SourceAccessType.PUBLIC_DOMAIN,
                functionalityStatus = SourceFunctionalityStatus.FULLY_FUNCTIONAL,
                officialUrl = "https://dlmf.nist.gov",
                adapterType = "MathCatalogProvider",
              ),
            kind = MathCatalogKind.DLMF_HTML_INDEX,
            endpointUrl = "https://dlmf.nist.gov/",
            authorLabel = "NIST Digital Library of Mathematical Functions",
            defaultSubject = "Special Functions & Analysis",
            defaultLanguage = "en",
            curatedEntries =
              listOf(
                DirectBookEntry("DLMF Chapter 1 — Algebraic and Analytic Methods", "https://dlmf.nist.gov/1", BookFormat.HTML),
                DirectBookEntry("DLMF Chapter 2 — Asymptotic Approximations", "https://dlmf.nist.gov/2", BookFormat.HTML),
                DirectBookEntry("DLMF Chapter 4 — Elementary Functions", "https://dlmf.nist.gov/4", BookFormat.HTML),
                DirectBookEntry("DLMF Chapter 5 — Gamma Function", "https://dlmf.nist.gov/5", BookFormat.HTML),
                DirectBookEntry("DLMF Chapter 10 — Bessel Functions", "https://dlmf.nist.gov/10", BookFormat.HTML),
                DirectBookEntry("DLMF Chapter 15 — Hypergeometric Function", "https://dlmf.nist.gov/15", BookFormat.HTML),
                DirectBookEntry("DLMF Chapter 18 — Orthogonal Polynomials", "https://dlmf.nist.gov/18", BookFormat.HTML),
                DirectBookEntry("DLMF Chapter 25 — Zeta and Related Functions", "https://dlmf.nist.gov/25", BookFormat.HTML),
              ),
          ),
      ),

      // 5. Paul's Online Math Notes (Lamar University)
      MathCatalogProvider(
        client = client,
        config =
          MathCatalogConfig(
            descriptor =
              ProviderDescriptor(
                id = "pauls_math_notes",
                name = "Paul's Online Math Notes",
                tier = ProviderTier.FREE,
                tagline = "Complete Algebra, Calculus I–III & Differential Equations lessons with worked examples",
                supportedLanguages = listOf("en"),
                supportsIsbn = false,
                requiresAuth = false,
                authNote = "No authentication required (Open HTML Lessons)",
                primaryCategory = MATH_STATS,
                categories = setOf(MATH_STATS, OPEN_TEXTBOOKS, ENGLISH_LIBRARIES),
                supportedFormats = listOf(BookFormat.HTML),
                accessType = SourceAccessType.FREE,
                functionalityStatus = SourceFunctionalityStatus.FULLY_FUNCTIONAL,
                officialUrl = "https://tutorial.math.lamar.edu",
                adapterType = "MathCatalogProvider",
              ),
            kind = MathCatalogKind.PAULS_MATH_NOTES,
            endpointUrl = "https://tutorial.math.lamar.edu/",
            authorLabel = "Paul Dawkins (Lamar University)",
            defaultSubject = "Calculus & Algebra",
            defaultLanguage = "en",
            curatedEntries =
              listOf(
                DirectBookEntry("College Algebra — Full Online Notes", "https://tutorial.math.lamar.edu/Classes/Alg/Alg.aspx", BookFormat.HTML, subject = "College Algebra"),
                DirectBookEntry("Calculus I — Limits, Derivatives & Integrals", "https://tutorial.math.lamar.edu/Classes/CalcI/CalcI.aspx", BookFormat.HTML, subject = "Calculus I"),
                DirectBookEntry("Calculus II — Integration Techniques & Series", "https://tutorial.math.lamar.edu/Classes/CalcII/CalcII.aspx", BookFormat.HTML, subject = "Calculus II"),
                DirectBookEntry("Calculus III — Multivariable & Vector Calculus", "https://tutorial.math.lamar.edu/Classes/CalcIII/CalcIII.aspx", BookFormat.HTML, subject = "Calculus III"),
                DirectBookEntry("Differential Equations — ODEs & Laplace Transforms", "https://tutorial.math.lamar.edu/Classes/DE/DE.aspx", BookFormat.HTML, subject = "Differential Equations"),
              ),
          ),
      ),

      // 6. Open Logic Project (Collaborative open-source mathematical logic PDFs)
      MathCatalogProvider(
        client = client,
        config =
          MathCatalogConfig(
            descriptor =
              ProviderDescriptor(
                id = "openlogic_project",
                name = "Open Logic Project",
                tier = ProviderTier.FREE,
                tagline = "Collaborative open textbooks on mathematical logic, set theory & computability (PDF)",
                supportedLanguages = listOf("en"),
                supportsIsbn = false,
                requiresAuth = false,
                authNote = "No authentication required (CC BY 4.0 Direct PDFs)",
                primaryCategory = MATH_STATS,
                categories = setOf(MATH_STATS, OPEN_TEXTBOOKS, CS_PROGRAMMING, ENGLISH_LIBRARIES),
                supportedFormats = listOf(BookFormat.PDF),
                accessType = SourceAccessType.OPEN_ACCESS,
                functionalityStatus = SourceFunctionalityStatus.FULLY_FUNCTIONAL,
                officialUrl = "https://builds.openlogicproject.org",
                adapterType = "MathCatalogProvider",
              ),
            kind = MathCatalogKind.HTML_PDF_INDEX,
            endpointUrl = "https://builds.openlogicproject.org/",
            authorLabel = "Open Logic Project",
            defaultSubject = "Mathematical Logic",
            defaultLanguage = "en",
            curatedEntries =
              listOf(
                DirectBookEntry("The Open Logic Text (Complete Edition PDF)", "https://builds.openlogicproject.org/open-logic-complete.pdf", BookFormat.PDF, "Comprehensive modular textbook covering sets, relations, first-order logic, completeness, incompleteness, and computability."),
                DirectBookEntry("Sets, Logic, Computation (Screen PDF)", "https://slc.openlogicproject.org/slc-screen.pdf", BookFormat.PDF, "Undergraduate introduction to naive set theory, first-order logic, Turing machines, and Gödel's incompleteness theorem."),
                DirectBookEntry("Incompleteness and Computability (Screen PDF)", "https://ic.openlogicproject.org/ic-screen.pdf", BookFormat.PDF, "Computability theory, recursive functions, arithmetization of syntax, and undecidability."),
                DirectBookEntry("Boxes and Diamonds: An Open Introduction to Modal Logic (PDF)", "https://bd.openlogicproject.org/bd-screen.pdf", BookFormat.PDF, "Kripke semantics, soundness, completeness, and modal proof systems."),
                DirectBookEntry("Set Theory: An Open Introduction (PDF)", "https://st.openlogicproject.org/settheory-screen.pdf", BookFormat.PDF, "Axiomatic set theory, ordinals, cardinals, and the Axiom of Choice."),
                DirectBookEntry("Intermediate Logic (Screen PDF)", "https://builds.openlogicproject.org/textbooks/intermediate-logic/il-screen.pdf", BookFormat.PDF, "Metalogic of first-order logic, compactness, Löwenheim-Skolem, and Turing machines."),
              ),
          ),
      ),

      // 7. J.S. Milne — Graduate Algebra, Galois Theory, Algebraic Number Theory & Geometry PDFs
      MathCatalogProvider(
        client = client,
        config =
          MathCatalogConfig(
            descriptor =
              ProviderDescriptor(
                id = "milne_math_notes",
                name = "J.S. Milne • Algebra & Number Theory",
                tier = ProviderTier.FREE,
                tagline = "University graduate notes on Group Theory, Galois Theory, Number Theory & Algebraic Geometry (PDF)",
                supportedLanguages = listOf("en"),
                supportsIsbn = false,
                requiresAuth = false,
                authNote = "No authentication required (Direct Author PDFs)",
                primaryCategory = MATH_STATS,
                categories = setOf(MATH_STATS, ACADEMIC_RESEARCH, OPEN_TEXTBOOKS, ENGLISH_LIBRARIES),
                supportedFormats = listOf(BookFormat.PDF),
                accessType = SourceAccessType.FREE,
                functionalityStatus = SourceFunctionalityStatus.FULLY_FUNCTIONAL,
                officialUrl = "https://www.jmilne.org/math/CourseNotes/",
                adapterType = "MathCatalogProvider",
              ),
            kind = MathCatalogKind.HTML_PDF_INDEX,
            endpointUrl = "https://www.jmilne.org/math/CourseNotes/",
            authorLabel = "James S. Milne",
            defaultSubject = "Abstract Algebra & Number Theory",
            defaultLanguage = "en",
            curatedEntries =
              listOf(
                DirectBookEntry("Group Theory — Course Notes (J.S. Milne PDF)", "https://www.jmilne.org/math/CourseNotes/GT.pdf", BookFormat.PDF, "Groups, Sylow theorems, composition series, solvable/nilpotent groups, and representations."),
                DirectBookEntry("Fields and Galois Theory — Course Notes (J.S. Milne PDF)", "https://www.jmilne.org/math/CourseNotes/FT.pdf", BookFormat.PDF, "Field extensions, Galois correspondence, solvability by radicals, and transcendental extensions."),
                DirectBookEntry("Algebraic Number Theory — Course Notes (J.S. Milne PDF)", "https://www.jmilne.org/math/CourseNotes/ANT.pdf", BookFormat.PDF, "Dedekind domains, class groups, unit theorem, valuations, and local/global fields."),
                DirectBookEntry("Algebraic Geometry — Course Notes (J.S. Milne PDF)", "https://www.jmilne.org/math/CourseNotes/AG.pdf", BookFormat.PDF, "Algebraic varieties, morphisms, dimension theory, schemes, and Bezout's theorem."),
                DirectBookEntry("Class Field Theory — Course Notes (J.S. Milne PDF)", "https://www.jmilne.org/math/CourseNotes/CFT.pdf", BookFormat.PDF, "Local and global class field theory, ideles, group cohomology, and Artin reciprocity."),
                DirectBookEntry("Modular Functions and Modular Forms (J.S. Milne PDF)", "https://www.jmilne.org/math/CourseNotes/MF.pdf", BookFormat.PDF, "Upper half-plane, Hecke operators, L-series, and automorphic forms."),
                DirectBookEntry("Abelian Varieties — Course Notes (J.S. Milne PDF)", "https://www.jmilne.org/math/CourseNotes/AV.pdf", BookFormat.PDF, "Rigidity, theorem of the cube, dual abelian varieties, and Tate modules."),
                DirectBookEntry("Lectures on Étale Cohomology (J.S. Milne PDF)", "https://www.jmilne.org/math/CourseNotes/LEC.pdf", BookFormat.PDF, "Grothendieck topologies, étale morphisms, sheaves, cohomology, and Weil conjectures."),
              ),
          ),
      ),

      // 8. Sheldon Axler — Linear Algebra Done Right (4e) & Measure Theory
      MathCatalogProvider(
        client = client,
        config =
          MathCatalogConfig(
            descriptor =
              ProviderDescriptor(
                id = "axler_math_books",
                name = "Sheldon Axler • Open Math Books",
                tier = ProviderTier.FREE,
                tagline = "Linear Algebra Done Right (4th Ed.) and Measure, Integration & Real Analysis (Open PDFs)",
                supportedLanguages = listOf("en"),
                supportsIsbn = false,
                requiresAuth = false,
                authNote = "No authentication required (CC BY-NC Open PDFs)",
                primaryCategory = MATH_STATS,
                categories = setOf(MATH_STATS, OPEN_TEXTBOOKS, ENGLISH_LIBRARIES),
                supportedFormats = listOf(BookFormat.PDF),
                accessType = SourceAccessType.OPEN_ACCESS,
                functionalityStatus = SourceFunctionalityStatus.FULLY_FUNCTIONAL,
                officialUrl = "https://linear.axler.net",
                adapterType = "MathCatalogProvider",
              ),
            kind = MathCatalogKind.HTML_PDF_INDEX,
            endpointUrl = "https://linear.axler.net/",
            authorLabel = "Sheldon Axler",
            defaultSubject = "Linear Algebra & Measure Theory",
            defaultLanguage = "en",
            curatedEntries =
              listOf(
                DirectBookEntry("Linear Algebra Done Right (4th Edition, Official Open PDF)", "https://linear.axler.net/LADR4e.pdf", BookFormat.PDF, "Vector spaces, linear maps, eigenvalues/eigenvectors, inner product spaces, spectral theorem, and determinants."),
                DirectBookEntry("Measure, Integration & Real Analysis (Springer Open PDF)", "https://measure.axler.net/MIRA.pdf", BookFormat.PDF, "Riemann vs Lebesgue integral, measure spaces, Lp spaces, Hilbert/Banach spaces, and Fourier analysis."),
              ),
          ),
      ),

      // 9. Boyd & Vandenberghe (Stanford) — Convex Optimization & Applied Linear Algebra
      MathCatalogProvider(
        client = client,
        config =
          MathCatalogConfig(
            descriptor =
              ProviderDescriptor(
                id = "boyd_stanford_math",
                name = "Boyd (Stanford) • Optimization & Linear Algebra",
                tier = ProviderTier.FREE,
                tagline = "Convex Optimization and Introduction to Applied Linear Algebra (Stanford Direct PDFs)",
                supportedLanguages = listOf("en"),
                supportsIsbn = false,
                requiresAuth = false,
                authNote = "No authentication required (Stanford Open PDFs)",
                primaryCategory = MATH_STATS,
                categories = setOf(MATH_STATS, CS_PROGRAMMING, SCIENCE_ENGINEERING, OPEN_TEXTBOOKS),
                supportedFormats = listOf(BookFormat.PDF),
                accessType = SourceAccessType.OPEN_ACCESS,
                functionalityStatus = SourceFunctionalityStatus.FULLY_FUNCTIONAL,
                officialUrl = "https://web.stanford.edu/~boyd/books.html",
                adapterType = "MathCatalogProvider",
              ),
            kind = MathCatalogKind.HTML_PDF_INDEX,
            endpointUrl = "https://web.stanford.edu/~boyd/books.html",
            authorLabel = "Stephen Boyd & Lieven Vandenberghe",
            defaultSubject = "Convex Optimization & Linear Algebra",
            defaultLanguage = "en",
            curatedEntries =
              listOf(
                DirectBookEntry("Convex Optimization (Boyd & Vandenberghe, Complete Book PDF)", "https://web.stanford.edu/~boyd/cvxbook/bv_cvxbook.pdf", BookFormat.PDF, "Convex sets, convex functions, duality, KKT conditions, interior-point methods, and applications."),
                DirectBookEntry("Introduction to Applied Linear Algebra — Vectors, Matrices, and Least Squares (PDF)", "https://web.stanford.edu/~boyd/vmls/vmls.pdf", BookFormat.PDF, "Vectors, norms, clustering, linear equations, QR factorization, and constrained least squares."),
              ),
          ),
      ),

      // 10. Jiří Lebl — Real Analysis, Differential Equations & Several Complex Variables
      MathCatalogProvider(
        client = client,
        config =
          MathCatalogConfig(
            descriptor =
              ProviderDescriptor(
                id = "jirka_lebl_math",
                name = "Jiří Lebl • Analysis & Diffy Qs",
                tier = ProviderTier.FREE,
                tagline = "Open university textbooks on Real Analysis I–II, Differential Equations & Complex Variables (PDF)",
                supportedLanguages = listOf("en"),
                supportsIsbn = false,
                requiresAuth = false,
                authNote = "No authentication required (CC BY-SA Open PDFs)",
                primaryCategory = MATH_STATS,
                categories = setOf(MATH_STATS, OPEN_TEXTBOOKS, SCIENCE_ENGINEERING, ENGLISH_LIBRARIES),
                supportedFormats = listOf(BookFormat.PDF),
                accessType = SourceAccessType.OPEN_ACCESS,
                functionalityStatus = SourceFunctionalityStatus.FULLY_FUNCTIONAL,
                officialUrl = "https://www.jirka.org/diffyqs/",
                adapterType = "MathCatalogProvider",
              ),
            kind = MathCatalogKind.HTML_PDF_INDEX,
            endpointUrl = "https://www.jirka.org/ra/",
            authorLabel = "Jiří Lebl",
            defaultSubject = "Real Analysis & Differential Equations",
            defaultLanguage = "en",
            curatedEntries =
              listOf(
                DirectBookEntry("Notes on Diffy Qs: Differential Equations for Engineers (PDF)", "https://www.jirka.org/diffyqs/diffyqs.pdf", BookFormat.PDF, "First-order ODEs, higher-order linear ODEs, systems of ODEs, Fourier series, PDEs, Laplace transforms, and power series."),
                DirectBookEntry("Basic Analysis I: Introduction to Real Analysis (Vol. 1 PDF)", "https://www.jirka.org/ra/realanal.pdf", BookFormat.PDF, "Real numbers, sequences, series, limits, continuity, differentiation, and Riemann integration."),
                DirectBookEntry("Basic Analysis II: Introduction to Real Analysis (Vol. 2 PDF)", "https://www.jirka.org/ra/realanal2.pdf", BookFormat.PDF, "Metric spaces, multivariable calculus, inverse/implicit function theorems, differential forms, and Lebesgue measure."),
                DirectBookEntry("Tasty Bits of Several Complex Variables (PDF)", "https://www.jirka.org/scv/scv.pdf", BookFormat.PDF, "Holomorphic functions of several complex variables, Hartogs extension, domains of holomorphy, and Cauchy-Riemann manifolds."),
              ),
          ),
      ),

      // 11. Oscar Levin — Discrete Mathematics: An Open Introduction
      MathCatalogProvider(
        client = client,
        config =
          MathCatalogConfig(
            descriptor =
              ProviderDescriptor(
                id = "discrete_math_open",
                name = "Discrete Mathematics • Open Textbook",
                tier = ProviderTier.FREE,
                tagline = "Oscar Levin's open discrete mathematics book: counting, sequences, logic & graph theory (PDF/HTML)",
                supportedLanguages = listOf("en"),
                supportsIsbn = false,
                requiresAuth = false,
                authNote = "No authentication required (CC BY-SA Open Textbook)",
                primaryCategory = MATH_STATS,
                categories = setOf(MATH_STATS, CS_PROGRAMMING, OPEN_TEXTBOOKS, ENGLISH_LIBRARIES),
                supportedFormats = listOf(BookFormat.PDF, BookFormat.HTML),
                accessType = SourceAccessType.OPEN_ACCESS,
                functionalityStatus = SourceFunctionalityStatus.FULLY_FUNCTIONAL,
                officialUrl = "https://discrete.openmathbooks.org",
                adapterType = "MathCatalogProvider",
              ),
            kind = MathCatalogKind.HTML_PDF_INDEX,
            endpointUrl = "https://discrete.openmathbooks.org/",
            authorLabel = "Oscar Levin",
            defaultSubject = "Discrete Mathematics & Combinatorics",
            defaultLanguage = "en",
            curatedEntries =
              listOf(
                DirectBookEntry("Discrete Mathematics: An Open Introduction (4th Edition, Full PDF)", "https://discrete.openmathbooks.org/pdfs/dmoi4.pdf", BookFormat.PDF, "Counting, combinatorics, sequences, mathematical logic, proofs, graph theory, trees, and generating functions."),
                DirectBookEntry("Discrete Mathematics: An Open Introduction (Interactive HTML Book)", "https://discrete.openmathbooks.org/dmoi4.html", BookFormat.HTML, "Web edition with interactive exercises across discrete structures, induction, and graph theory."),
              ),
          ),
      ),

      // 12. Stitz-Zeager — College Algebra, Trigonometry & Precalculus Open PDFs
      MathCatalogProvider(
        client = client,
        config =
          MathCatalogConfig(
            descriptor =
              ProviderDescriptor(
                id = "stitz_zeager_math",
                name = "Stitz-Zeager • Algebra & Precalculus",
                tier = ProviderTier.FREE,
                tagline = "Open-source College Algebra, Trigonometry, and Precalculus full textbooks (PDF)",
                supportedLanguages = listOf("en"),
                supportsIsbn = false,
                requiresAuth = false,
                authNote = "No authentication required (CC BY-NC-SA Direct PDFs)",
                primaryCategory = MATH_STATS,
                categories = setOf(MATH_STATS, OPEN_TEXTBOOKS, ENGLISH_LIBRARIES),
                supportedFormats = listOf(BookFormat.PDF),
                accessType = SourceAccessType.OPEN_ACCESS,
                functionalityStatus = SourceFunctionalityStatus.FULLY_FUNCTIONAL,
                officialUrl = "https://www.stitz-zeager.com",
                adapterType = "MathCatalogProvider",
              ),
            kind = MathCatalogKind.HTML_PDF_INDEX,
            endpointUrl = "https://www.stitz-zeager.com/",
            authorLabel = "Carl Stitz & Jeff Zeager",
            defaultSubject = "College Algebra & Precalculus",
            defaultLanguage = "en",
            curatedEntries =
              listOf(
                DirectBookEntry("College Algebra (Stitz-Zeager Open Textbook PDF)", "https://www.stitz-zeager.com/szca07042013.pdf", BookFormat.PDF, "Functions, polynomials, rational functions, exponentials, logarithms, systems of equations, matrices, and sequences."),
                DirectBookEntry("Trigonometry (Stitz-Zeager Open Textbook PDF)", "https://www.stitz-zeager.com/szct07042013.pdf", BookFormat.PDF, "Trigonometric functions, identities, inverse trig functions, polar coordinates, complex numbers, and vectors."),
                DirectBookEntry("Precalculus — Complete Algebra & Trigonometry Combined (PDF)", "https://www.stitz-zeager.com/szprecalculus07042013.pdf", BookFormat.PDF, "Comprehensive precalculus text combining college algebra, conic sections, and trigonometry with worked exercises."),
              ),
          ),
      ),

      // 13. Columbia Stacks Project — Graduate Algebraic Geometry & Commutative Algebra
      MathCatalogProvider(
        client = client,
        config =
          MathCatalogConfig(
            descriptor =
              ProviderDescriptor(
                id = "stacks_project",
                name = "Columbia • Stacks Project",
                tier = ProviderTier.FREE,
                tagline = "Open-source textbook & 125-chapter encyclopedia on Algebraic Geometry & Commutative Algebra",
                supportedLanguages = listOf("en"),
                supportsIsbn = false,
                requiresAuth = false,
                authNote = "No authentication required (GFDL PDF + HTML)",
                primaryCategory = MATH_STATS,
                categories = setOf(MATH_STATS, ACADEMIC_RESEARCH, OPEN_TEXTBOOKS),
                supportedFormats = listOf(BookFormat.PDF, BookFormat.HTML),
                accessType = SourceAccessType.OPEN_ACCESS,
                functionalityStatus = SourceFunctionalityStatus.FULLY_FUNCTIONAL,
                officialUrl = "https://stacks.math.columbia.edu",
                adapterType = "MathCatalogProvider",
              ),
            kind = MathCatalogKind.STACKS_PROJECT_INDEX,
            endpointUrl = "https://stacks.math.columbia.edu/browse",
            authorLabel = "The Stacks Project Authors (Columbia University)",
            defaultSubject = "Algebraic Geometry & Commutative Algebra",
            defaultLanguage = "en",
            curatedEntries =
              listOf(
                DirectBookEntry("The Stacks Project — Complete Book (PDF)", "https://stacks.math.columbia.edu/download/book.pdf", BookFormat.PDF, "7,000+ page reference on commutative algebra, sheaves, schemes, cohomology, algebraic spaces, and stacks."),
              ),
          ),
      ),

      // 14. Evan Chen — An Infinitely Large Napkin (Olympiad to Graduate Mathematics PDF)
      MathCatalogProvider(
        client = client,
        config =
          MathCatalogConfig(
            descriptor =
              ProviderDescriptor(
                id = "evan_chen_napkin",
                name = "Evan Chen • Infinitely Large Napkin",
                tier = ProviderTier.FREE,
                tagline = "Unified open book bridging olympiad & university algebra, topology, analysis & number theory (PDF)",
                supportedLanguages = listOf("en"),
                supportsIsbn = false,
                requiresAuth = false,
                authNote = "No authentication required (Direct Author PDF)",
                primaryCategory = MATH_STATS,
                categories = setOf(MATH_STATS, OPEN_TEXTBOOKS, ENGLISH_LIBRARIES),
                supportedFormats = listOf(BookFormat.PDF),
                accessType = SourceAccessType.FREE,
                functionalityStatus = SourceFunctionalityStatus.FULLY_FUNCTIONAL,
                officialUrl = "https://web.evanchen.cc/napkin.html",
                adapterType = "MathCatalogProvider",
              ),
            kind = MathCatalogKind.HTML_PDF_INDEX,
            endpointUrl = "https://venhance.github.io/napkin/",
            authorLabel = "Evan Chen",
            defaultSubject = "Pure Mathematics & Competitions",
            defaultLanguage = "en",
            curatedEntries =
              listOf(
                DirectBookEntry("An Infinitely Large Napkin (Complete Book PDF)", "https://venhance.github.io/napkin/Napkin.pdf", BookFormat.PDF, "Groups, rings, metric & topological spaces, linear algebra, complex analysis, representation theory, algebraic number theory, category theory, and probability."),
              ),
          ),
      ),
    )
}
