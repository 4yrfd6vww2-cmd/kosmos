package com.yulia.kosmos.ui.theme

data class CosmosTheme(val name: String, val colorStart: Long, val colorEnd: Long)

/** Theme presets shown as swatches in Settings — same palette as the design mockup. */
val cosmosThemes = listOf(
    CosmosTheme("Космос (фиолетовый)", 0xFF7C3AED, 0xFF0891B2),
    CosmosTheme("Глубина (бирюзовый)", 0xFF0891B2, 0xFF0F766E),
    CosmosTheme("Марс (красный)", 0xFFBE123C, 0xFF7C2D12),
    CosmosTheme("Графит", 0xFF334155, 0xFF0F172A)
)
