package com.example.myapplication.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.ai.AiCredentialsStore
import com.example.myapplication.data.ai.AiProvider
import com.example.myapplication.data.ai.byok.BridgeEffect
import com.example.myapplication.data.ai.byok.ByokConnector
import com.example.myapplication.data.ai.byok.ByokVault
import com.example.myapplication.data.ai.byok.Cap
import com.example.myapplication.data.ai.byok.ConnectParams
import com.example.myapplication.data.ai.byok.ConnectionProfile
import com.example.myapplication.data.ai.byok.FingerprintLevel
import com.example.myapplication.data.ai.byok.ModelInfo
import com.example.myapplication.data.ai.byok.OriginRejection
import com.example.myapplication.data.ai.byok.ProbeOutcome
import com.example.myapplication.data.ai.byok.ProviderSpec
import com.example.myapplication.data.ai.byok.SaveResult
import com.example.myapplication.data.ai.byok.TargetProblem
import com.example.myapplication.data.ai.byok.TargetResult
import com.example.myapplication.sync.supabase.ApiKeySyncRepository
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val CUSTOM_SPEC_ID = "custom_openai"

/** Шаги мастера: ввод ключа → выбор адреса назначения → (регион или адрес) → проверка → итог и модели. */
enum class ConnectStep { INPUT, CHOOSE, DETAILS, CHECKING, RESULT }

/** Почему адрес назначения не получился: для текста под полем. */
data class ConnectProblem(val kind: TargetProblem, val rejection: OriginRejection?)

data class AiConnectUiState(
    val input: String = "",
    val showKey: Boolean = false,
    val step: ConnectStep = ConnectStep.INPUT,
    val level: FingerprintLevel? = null,
    /** Кандидаты по отпечатку ключа. Пусто — показываем весь список. */
    val candidates: ImmutableList<ProviderSpec> = persistentListOf(),
    val allSpecs: ImmutableList<ProviderSpec> = persistentListOf(),
    val showAll: Boolean = false,
    /** Список открыт вручную, без распознавания по ключу: подсказка не должна говорить о неудаче. */
    val manualPick: Boolean = false,
    val selected: ProviderSpec? = null,
    val region: String? = null,
    val customUrl: String = "",
    val allowLocal: Boolean = false,
    val problem: ConnectProblem? = null,
    /** Источник, на который уйдёт ключ (показывается пользователю до и после проверки). */
    val destination: String? = null,
    val outcome: ProbeOutcome? = null,
    val models: ImmutableList<ModelInfo> = persistentListOf(),
    val modelQuery: String = "",
    val selectedModelId: String? = null,
    val manualModel: String = "",
    val busy: Boolean = false,
    val duplicate: Boolean = false,
    val profiles: ImmutableList<ConnectionProfile> = persistentListOf(),
    /** Провайдер, однозначно распознанный по ключу ещё на экране ввода (локально, без сети). */
    val detected: ProviderSpec? = null,
    /** Свой OpenAI-совместимый адрес из раскрывающейся строки экрана ввода. */
    val endpoint: String = "",
    /** Имя только что сохранённого подключения: шторка сообщает о нём и закрывается. */
    val savedLabel: String? = null,
) {
    val isBusy: Boolean get() = busy || step == ConnectStep.CHECKING

    /** Результат допускает сохранение: ключ принят либо ошибка не доказывает, что он плохой. */
    val canSave: Boolean
        get() = outcome?.let { it.isValid || it.allowsSaveUnverified } == true

    val verified: Boolean get() = outcome?.isValid == true

    /** Платный тест нужен, когда безопасной проверки нет, и только с выбранной моделью. */
    val canTestWithRequest: Boolean
        get() = outcome is ProbeOutcome.Unverifiable && !busy && effectiveModelId() != null

    fun effectiveModelId(): String? =
        selectedModelId?.takeIf { it.isNotBlank() }
            ?: manualModel.trim().takeIf { it.isNotEmpty() }
            ?: selected?.defaultModel
}

/**
 * ViewModel шторки AI Connect (Universal BYOK).
 *
 * Ключ не покидает устройство, пока пользователь не выбрал адрес назначения. Распознавание по
 * отпечатку ([ByokConnector.classify]) локальное; неоднозначный ключ никогда не рассылается
 * нескольким провайдерам «для проверки», выбор делает человек.
 */
class AiConnectViewModel(
    private val connector: ByokConnector,
    private val vault: ByokVault,
    legacyStore: AiCredentialsStore,
    private val apiKeySyncRepository: ApiKeySyncRepository,
) : ViewModel() {

    private val local = MutableStateFlow(
        AiConnectUiState(allSpecs = connector.specs.toImmutableList()),
    )

    /** Проверенный адрес для текущей попытки; без ключа внутри. */
    private var target: TargetResult.Ok? = null

    val uiState: StateFlow<AiConnectUiState> =
        combine(local, vault.profiles) { state, profiles ->
            state.copy(profiles = profiles.toImmutableList())
        }.stateIn(viewModelScope, SharingStarted.Eagerly, local.value)

    init {
        // Ключ, пришедший облачной синхронизацией (или подключённый до Universal BYOK), становится профилем.
        viewModelScope.launch {
            legacyStore.connectedProviders.collect { vault.reconcileLegacy() }
        }
    }

    fun onInputChange(text: String) {
        val result = connector.classify(text.trim())
        val detected = result.candidates.singleOrNull()?.takeIf { result.level == FingerprintLevel.HIGH }
        local.update { it.copy(input = text, detected = detected, problem = null, duplicate = false) }
    }

    fun setEndpoint(url: String) = local.update { it.copy(endpoint = url) }

    /**
     * Главная кнопка экрана ввода. Свой адрес важнее распознавания; распознанный провайдер проверяется сразу
     * (кнопка и подпись под ней называют, куда уйдёт ключ); иначе — выбор из списка.
     */
    fun submit() {
        val state = local.value
        if (state.input.isBlank() || state.isBusy) return
        val custom = state.allSpecs.firstOrNull { it.id == CUSTOM_SPEC_ID }
        val detected = state.detected
        when {
            state.endpoint.isNotBlank() && custom != null -> {
                local.update {
                    it.copy(selected = custom, region = null, customUrl = state.endpoint.trim(), allowLocal = false, problem = null, duplicate = false)
                }
                startCheck()
            }
            detected != null -> choose(detected)
            else -> next()
        }
    }

    fun consumeSaved() = local.update { it.copy(savedLabel = null) }

    fun toggleShowKey() = local.update { it.copy(showKey = !it.showKey) }

    /** Шторку закрыли: набранный и не сохранённый ключ не должен дожидаться следующего открытия. */
    fun discardDraft() {
        target = null
        local.update { fresh(it) }
    }

    /** Ссылка «Получить ключ»: у выбранного или распознанного провайдера своя, иначе Google AI Studio (бесплатный старт). */
    fun apiKeyUrlForCurrentInput(): String {
        val state = local.value
        val own = (state.selected ?: state.candidates.singleOrNull())?.apiKeyUrl?.takeIf { it.isNotBlank() }
        return own ?: state.detected?.apiKeyUrl?.takeIf { it.isNotBlank() } ?: AiProvider.GEMINI.apiKeyUrl
    }

    /** «Далее»: локальное распознавание, сеть не используется. */
    fun next() {
        val state = local.value
        val key = state.input.trim()
        if (key.isEmpty() || state.isBusy) return
        val result = connector.classify(key)
        local.update {
            it.copy(
                step = ConnectStep.CHOOSE,
                level = result.level,
                candidates = result.candidates.toImmutableList(),
                showAll = result.candidates.isEmpty(),
                manualPick = false,
                problem = null,
            )
        }
    }

    /** Вручную: другой провайдер, свой адрес, локальный сервер (ключ может быть пустым). */
    fun openPicker() {
        local.update {
            it.copy(step = ConnectStep.CHOOSE, level = FingerprintLevel.UNKNOWN, candidates = persistentListOf(), showAll = true, manualPick = true, problem = null)
        }
    }

    fun showAllProviders() = local.update { it.copy(showAll = true) }

    /** Нажатие на карточку провайдера = подтверждение адреса назначения, если ничего дополнительно не нужно. */
    fun choose(spec: ProviderSpec) {
        local.update {
            it.copy(
                selected = spec,
                region = spec.regions.keys.firstOrNull(),
                customUrl = "",
                allowLocal = spec.isLocal,
                problem = null,
                duplicate = false,
            )
        }
        if (spec.needsRegion || spec.needsBaseUrl) {
            local.update { it.copy(step = ConnectStep.DETAILS) }
        } else {
            startCheck()
        }
    }

    fun setRegion(region: String) = local.update { it.copy(region = region, problem = null) }
    fun setCustomUrl(url: String) = local.update { it.copy(customUrl = url, problem = null) }
    fun setAllowLocal(allow: Boolean) = local.update { it.copy(allowLocal = allow, problem = null) }

    fun confirmDetails() = startCheck()

    fun back() {
        target = null
        local.update {
            when (it.step) {
                ConnectStep.RESULT, ConnectStep.DETAILS ->
                    it.copy(step = ConnectStep.CHOOSE, outcome = null, models = persistentListOf(), problem = null, duplicate = false)
                ConnectStep.CHOOSE -> it.copy(step = ConnectStep.INPUT, selected = null, problem = null)
                else -> it
            }
        }
    }

    fun setModelQuery(query: String) = local.update { it.copy(modelQuery = query) }
    fun selectModel(id: String) = local.update { it.copy(selectedModelId = id, manualModel = "") }
    fun setManualModel(text: String) = local.update { it.copy(manualModel = text, selectedModelId = null) }

    /**
     * Нажатие на модель в списке = выбор и сохранение сразу: отдельная кнопка «Сохранить» внизу длинного списка
     * оставалась незамеченной, а выход из шторки выбрасывал набранный ключ. Шторка закроется сама
     * ([AiConnectUiState.savedLabel]), карточка настроек обновится по [ByokConnector.changes].
     */
    fun pickModel(id: String) {
        if (local.value.busy) return
        selectModel(id)
        save()
    }

    private fun startCheck() {
        val state = local.value
        val spec = state.selected ?: return
        val key = state.input.trim()
        if (key.isEmpty() && !spec.keyOptional) return

        val resolved = connector.resolve(
            spec,
            ConnectParams(region = state.region, customBaseUrl = state.customUrl, allowLocal = state.allowLocal),
        )
        when (resolved) {
            is TargetResult.Invalid -> {
                // Адрес не прошёл проверку: в сеть ничего не уходит, остаёмся на шаге с полями.
                local.update {
                    it.copy(
                        step = if (spec.needsRegion || spec.needsBaseUrl) ConnectStep.DETAILS else ConnectStep.CHOOSE,
                        problem = ConnectProblem(resolved.problem, resolved.rejection),
                    )
                }
            }
            is TargetResult.Ok -> {
                target = resolved
                local.update {
                    it.copy(step = ConnectStep.CHECKING, busy = true, problem = null, destination = resolved.origin, outcome = null)
                }
                viewModelScope.launch {
                    val check = connector.check(resolved, key)
                    val default = ByokConnector.defaultModelFor(spec, check.models)
                    local.update {
                        it.copy(
                            step = ConnectStep.RESULT,
                            busy = false,
                            outcome = check.outcome,
                            models = check.models.toImmutableList(),
                            modelQuery = "",
                            selectedModelId = default?.id,
                            manualModel = "",
                        )
                    }
                }
            }
        }
    }

    /** Проверка запросом на генерацию. Вызывается только после явного нажатия с пояснением про токены. */
    fun testWithRequest() {
        val state = local.value
        val resolved = target ?: return
        val model = state.effectiveModelId() ?: return
        if (state.busy) return
        local.update { it.copy(busy = true) }
        viewModelScope.launch {
            val outcome = connector.testGenerate(resolved, state.input.trim(), model)
            local.update { it.copy(busy = false, outcome = outcome) }
        }
    }

    fun save() {
        val state = local.value
        val resolved = target ?: return
        if (!state.canSave || state.busy) return
        val modelId = state.effectiveModelId()
        val info = state.models.firstOrNull { it.id == modelId }
        val vision = info?.capabilities?.vision == Cap.YES ||
            (info == null && resolved.spec.supportsVision && modelId == resolved.spec.defaultModel)
        local.update { it.copy(busy = true) }
        viewModelScope.launch {
            val result = connector.save(resolved, state.input.trim(), state.verified, modelId, vision)
            when (result) {
                is SaveResult.Duplicate -> local.update { it.copy(busy = false, duplicate = true) }
                is SaveResult.Saved -> {
                    target = null
                    local.update { fresh(it).copy(savedLabel = resolved.spec.displayName) }
                    applyEffect(result.effect)
                }
            }
        }
    }

    fun delete(profile: ConnectionProfile) {
        viewModelScope.launch { applyEffect(connector.delete(profile.id)) }
    }

    /** Облачная синхронизация касается только 7 встроенных провайдеров (как и раньше). */
    private suspend fun applyEffect(effect: BridgeEffect) {
        when (effect) {
            BridgeEffect.None -> Unit
            is BridgeEffect.Push -> apiKeySyncRepository.pushKey(effect.provider)
            is BridgeEffect.Delete -> apiKeySyncRepository.deleteKey(effect.provider)
        }
    }

    /** Чистое начальное состояние мастера; список провайдеров и профили сохраняются. */
    private fun fresh(old: AiConnectUiState) = AiConnectUiState(allSpecs = old.allSpecs)
}
