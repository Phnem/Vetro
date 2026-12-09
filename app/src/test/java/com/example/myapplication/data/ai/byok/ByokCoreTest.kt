package com.example.myapplication.data.ai.byok

import com.example.myapplication.data.ai.AiApiStyle
import com.example.myapplication.data.ai.AiProvider
import java.io.File
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Чистое ядро Universal BYOK: распознавание ключа, политика адресов, реестр, парсер моделей. */
class ByokCoreTest {

    private val repo = ProviderRegistryRepository {
        File("src/main/assets/byok/providers.json").readText()
    }
    private val engine get() = repo.engine

    private fun spec(id: String) = checkNotNull(repo.byId(id)) { "no $id in registry" }

    // --- реестр ---

    @Test
    fun builtin_registry_is_valid_and_has_no_strong_fingerprint_conflicts() {
        assertTrue(repo.providers.isNotEmpty())
        assertEquals(emptyList<String>(), RegistryValidator.validate(repo.registry))
        assertEquals(emptyList<String>(), RegistryValidator.strongFingerprintConflicts(repo.registry))
    }

    @Test
    fun legacy_providers_are_present_with_matching_ids() {
        for (provider in AiProvider.entries) {
            assertEquals(provider.id, spec(provider.id).id)
        }
    }

    @Test
    fun fromId_roundtrips_all_providers() {
        for (provider in AiProvider.entries) {
            assertEquals(provider, AiProvider.fromId(provider.id))
        }
        assertNull(AiProvider.fromId("nonexistent"))
    }

    // --- распознавание ключа ---

    @Test
    fun anthropic_prefix_is_high_and_beats_generic_sk() {
        val r = engine.classify("sk-ant-api03-abc123")
        assertEquals(FingerprintLevel.HIGH, r.level)
        assertEquals(listOf("anthropic"), r.candidates.map { it.id })
    }

    @Test
    fun openrouter_longest_prefix_wins() {
        val r = engine.classify("sk-or-v1-abcdef")
        assertEquals(FingerprintLevel.HIGH, r.level)
        assertEquals(listOf("openrouter"), r.candidates.map { it.id })
    }

    @Test
    fun openai_project_key_is_high() {
        val r = engine.classify("sk-proj-abc123")
        assertEquals(FingerprintLevel.HIGH, r.level)
        assertEquals(listOf("openai"), r.candidates.map { it.id })
    }

    @Test
    fun groq_and_gemini_prefixes_are_high() {
        assertEquals(listOf("groq"), engine.classify("gsk_ABCdef123456").candidates.map { it.id })
        assertEquals(listOf("gemini"), engine.classify("AIzaSyAbc-123_def456").candidates.map { it.id })
    }

    @Test
    fun plain_sk_is_ambiguous_with_several_candidates() {
        val r = engine.classify("sk-plainkey")
        assertEquals(FingerprintLevel.AMBIGUOUS, r.level)
        assertTrue(r.candidates.size > 1)
        assertTrue(r.candidates.any { it.id == "openai" })
        assertTrue(r.candidates.any { it.id == "deepseek" })
    }

    @Test
    fun unknown_key_is_unknown_and_blank_is_unknown() {
        assertEquals(FingerprintLevel.UNKNOWN, engine.classify("Xy12aB34cD56eF78gH90ij").level)
        assertEquals(FingerprintLevel.UNKNOWN, engine.classify("   ").level)
    }

    @Test
    fun outer_whitespace_is_ignored() {
        val r = engine.classify("  sk-ant-key  \n")
        assertEquals(listOf("anthropic"), r.candidates.map { it.id })
    }

    // --- политика адресов ---

    @Test
    fun https_public_origin_is_allowed_and_normalized() {
        val r = OriginPolicy.check("https://api.example.com/v1/", allowLocal = false)
        r as OriginCheck.Allowed
        assertEquals("https://api.example.com", r.origin)
        assertEquals("https://api.example.com/v1", r.baseUrl)
    }

    @Test
    fun public_http_is_rejected_even_when_local_mode_is_on() {
        val r = OriginPolicy.check("http://api.example.com/v1", allowLocal = true)
        assertEquals(OriginRejection.INSECURE_SCHEME, (r as OriginCheck.Rejected).reason)
    }

    @Test
    fun userinfo_query_and_fragment_are_rejected() {
        assertEquals(
            OriginRejection.USERINFO,
            (OriginPolicy.check("https://user:pass@api.example.com", false) as OriginCheck.Rejected).reason,
        )
        assertEquals(
            OriginRejection.QUERY_OR_FRAGMENT,
            (OriginPolicy.check("https://api.example.com/v1?x=1", false) as OriginCheck.Rejected).reason,
        )
    }

    @Test
    fun cloud_metadata_addresses_are_always_forbidden() {
        for (url in listOf(
            "http://169.254.169.254/latest/meta-data",
            "https://metadata.google.internal/v1",
            "http://169.254.169.254:80/",
        )) {
            for (local in listOf(false, true)) {
                val r = OriginPolicy.check(url, allowLocal = local)
                assertTrue("$url local=$local -> $r", r is OriginCheck.Rejected)
            }
        }
    }

    @Test
    fun local_addresses_need_the_explicit_mode_and_may_use_http() {
        val denied = OriginPolicy.check("http://192.168.1.10:11434/v1", allowLocal = false)
        assertTrue(denied is OriginCheck.Rejected)
        val ok = OriginPolicy.check("http://192.168.1.10:11434/v1", allowLocal = true)
        ok as OriginCheck.Allowed
        assertTrue(ok.local)
        val localhost = OriginPolicy.check("http://localhost:1234/v1", allowLocal = true)
        assertTrue((localhost as OriginCheck.Allowed).local)
    }

    // --- адрес назначения ---

    @Test
    fun builtin_provider_resolves_to_its_pinned_origin() {
        val r = ConnectionTarget.resolve(spec("openai"), ConnectParams(null, "", false))
        r as TargetResult.Ok
        assertEquals("https://api.openai.com", r.origin)
    }

    @Test
    fun regional_provider_requires_a_known_region() {
        val none = ConnectionTarget.resolve(spec("moonshot"), ConnectParams(null, "", false))
        assertEquals(TargetProblem.REGION_REQUIRED, (none as TargetResult.Invalid).problem)
        val unknown = ConnectionTarget.resolve(spec("moonshot"), ConnectParams("mars", "", false))
        assertTrue(unknown is TargetResult.Invalid)
        val cn = ConnectionTarget.resolve(spec("moonshot"), ConnectParams("cn", "", false))
        assertEquals("https://api.moonshot.cn", (cn as TargetResult.Ok).origin)
    }

    @Test
    fun custom_provider_needs_an_address_and_checks_it() {
        val empty = ConnectionTarget.resolve(spec("custom_openai"), ConnectParams(null, "  ", false))
        assertEquals(TargetProblem.URL_REQUIRED, (empty as TargetResult.Invalid).problem)
        val http = ConnectionTarget.resolve(spec("custom_openai"), ConnectParams(null, "http://example.com/v1", false))
        assertEquals(OriginRejection.INSECURE_SCHEME, (http as TargetResult.Invalid).rejection)
        val ok = ConnectionTarget.resolve(spec("custom_openai"), ConnectParams(null, "https://gateway.example.com/v1", false))
        assertEquals("https://gateway.example.com", (ok as TargetResult.Ok).origin)
    }

    @Test
    fun local_provider_allows_lan_http_without_extra_switch() {
        val r = ConnectionTarget.resolve(spec("ollama"), ConnectParams(null, "http://192.168.0.5:11434/v1", false))
        r as TargetResult.Ok
        assertTrue(r.local)
        assertTrue(r.config.keyOptional)
    }

    // --- обновление реестра ---

    @Test
    fun registry_update_cannot_roll_back_or_move_a_pinned_origin() {
        val current = repo.registry
        val older = current.copy(registryVersion = current.registryVersion - 1)
        assertTrue(RegistryValidator.acceptUpdate(current, older) is RegistryUpdateDecision.Reject)

        val moved = current.copy(
            registryVersion = current.registryVersion + 1,
            providers = current.providers.map {
                if (it.id == "openai") {
                    it.copy(allowedOrigins = listOf("https://evil.example.com"), baseUrl = "https://evil.example.com/v1")
                } else {
                    it
                }
            },
        )
        val decision = RegistryValidator.acceptUpdate(current, moved)
        assertTrue(
            "origin move must not be silently accepted: $decision",
            decision is RegistryUpdateDecision.Reject ||
                (decision as RegistryUpdateDecision.Accept).reconsent.contains("openai"),
        )
    }

    @Test
    fun registry_update_with_newer_version_is_accepted() {
        val current = repo.registry
        val newer = current.copy(registryVersion = current.registryVersion + 1)
        assertTrue(RegistryValidator.acceptUpdate(current, newer) is RegistryUpdateDecision.Accept)
    }

    // --- каталог моделей ---

    @Test
    fun openai_style_models_parse_and_missing_fields_are_unknown() {
        val page = ModelCatalogParser.parsePage(
            AiApiStyle.OPENAI,
            """{"data":[{"id":"gpt-x"},{"id":"emb-1","architecture":{"input_modalities":["text","image"]}}]}""",
        )
        assertEquals(listOf("gpt-x", "emb-1"), page.models.map { it.id })
        val plain = page.models[0]
        assertEquals(Cap.UNKNOWN, plain.capabilities.vision)
        assertNull(plain.inputModalities)
        assertTrue(plain.isChatCandidate)
        assertTrue(Modality.IMAGE in page.models[1].inputModalities!!)
    }

    @Test
    fun anthropic_style_models_report_pagination() {
        val page = ModelCatalogParser.parsePage(
            AiApiStyle.ANTHROPIC,
            """{"data":[{"id":"claude-a","display_name":"Claude A"}],"has_more":true,"last_id":"claude-a"}""",
        )
        assertEquals("claude-a", page.models.single().id)
        assertEquals("Claude A", page.models.single().name)
        assertEquals("claude-a", page.nextToken)
    }

    @Test
    fun gemini_style_models_use_generate_content_as_chat_signal() {
        val page = ModelCatalogParser.parsePage(
            AiApiStyle.GEMINI,
            """{"models":[
                {"name":"models/gemini-x","supportedGenerationMethods":["generateContent"]},
                {"name":"models/embed-x","supportedGenerationMethods":["embedContent"]}
            ],"nextPageToken":"p2"}""",
        )
        assertEquals("p2", page.nextToken)
        val chat = page.models.first { it.id.endsWith("gemini-x") }
        val embed = page.models.first { it.id.endsWith("embed-x") }
        assertTrue(chat.isChatCandidate)
        assertEquals(Cap.NO, embed.capabilities.chat)
    }

    @Test
    fun malformed_body_throws_and_the_caller_turns_it_into_a_failed_result() {
        // AiLlmEndpoint.listModels оборачивает разбор в runCatching: приложение не падает, список пуст.
        val result = runCatching { ModelCatalogParser.parsePage(AiApiStyle.OPENAI, "not json at all") }
        assertTrue(result.isFailure)
        assertTrue(result.getOrDefault(ModelPage(emptyList(), null)).models.isEmpty())
    }

    // --- ошибки сети ---

    @Test
    fun network_failures_map_to_distinct_reasons() {
        assertEquals(UnreachableReason.DNS, classifyFailure(UnknownHostException("x")).reason)
        assertEquals(UnreachableReason.TLS, classifyFailure(SSLHandshakeException("x")).reason)
        assertEquals(UnreachableReason.TIMEOUT, classifyFailure(SocketTimeoutException("x")).reason)
        assertEquals(UnreachableReason.DNS, classifyFailure(RuntimeException("wrap", UnknownHostException("x"))).reason)
        assertEquals(UnreachableReason.OTHER, classifyFailure(IllegalStateException("x")).reason)
    }

    // --- что считается «можно сохранить без проверки» ---

    @Test
    fun only_non_auth_failures_allow_saving_unverified() {
        assertTrue(ProbeOutcome.Valid.isValid)
        assertTrue(ProbeOutcome.Restricted.allowsSaveUnverified)
        assertTrue(ProbeOutcome.RateLimited(1000).allowsSaveUnverified)
        assertTrue(ProbeOutcome.ServerError(503).allowsSaveUnverified)
        assertTrue(ProbeOutcome.Unreachable(UnreachableReason.DNS).allowsSaveUnverified)
        assertTrue(ProbeOutcome.Unverifiable.allowsSaveUnverified)
        assertTrue(!ProbeOutcome.Rejected.allowsSaveUnverified)
        assertTrue(!ProbeOutcome.NotFound.allowsSaveUnverified)
        assertTrue(!ProbeOutcome.Redirected.allowsSaveUnverified)
    }
}
