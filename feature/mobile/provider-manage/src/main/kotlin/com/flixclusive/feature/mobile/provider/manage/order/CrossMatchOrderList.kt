package com.flixclusive.feature.mobile.provider.manage.order

import com.flixclusive.model.provider.ProviderMetadata

internal fun List<ProviderMetadata>.updatedWith(incoming: List<ProviderMetadata>): List<ProviderMetadata> {
    val incomingById = incoming.associateBy { it.id }
    if (incomingById.keys != map { it.id }.toSet()) return incoming

    return map { incomingById.getValue(it.id) }
}
