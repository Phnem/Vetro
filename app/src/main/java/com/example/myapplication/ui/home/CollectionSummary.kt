package com.example.myapplication.ui.home

import androidx.compose.runtime.Immutable
import com.example.myapplication.data.models.MediaType

/** Числа для шапки главной: сколько тайтлов каждого типа и сколько из них выходит сейчас. */
@Immutable
data class CollectionSummary(
    val counts: Map<MediaType, Int> = emptyMap(),
    val airing: Int = 0,
)
