/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.SearchResponse

/**
 * r54 (sweep 50028293996): a CloudStream extension implements either the paged search (`search(query, page)`, newer
 * extensions such as XDMovies, Vega, TamilMV, Anikage) or the old one (`search(query)`). The paged call falls back to
 * the old one inside CloudStream's MainAPI, so asking the paged one first reaches both; asking the old one first threw
 * "An operation is not implemented" for every paged-only extension (15 of the first 80 in the sweep), and the
 * catalog's source finder skipped them. Every first-page search of an extension goes through here.
 */
suspend fun MainAPI.searchFirstPage(query: String): List<SearchResponse> =
    try { search(query, 1)?.items } catch (_: NotImplementedError) { null } ?: search(query).orEmpty()
