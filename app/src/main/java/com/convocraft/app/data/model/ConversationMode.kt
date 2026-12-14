package com.convocraft.app.data.model

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BusinessCenter
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * The real-life conversation contexts ConvoCraft supports.
 * Each mode shapes the system prompt, tone presets, and UI accent.
 */
enum class ConversationMode(
    val id: String,
    val label: String,
    val shortLabel: String,
    val description: String,
    val icon: ImageVector,
    val defaultTone: String,
    val tonePresets: List<String>,
) {
    PROFESSIONAL(
        id = "professional",
        label = "Professional / Workplace",
        shortLabel = "Professional",
        description = "Colleagues, managers, clients, and HR.",
        icon = Icons.Outlined.WorkOutline,
        defaultTone = "Clear & respectful",
        tonePresets = listOf(
            "Clear & respectful",
            "Confident",
            "Diplomatic",
            "Direct but polite",
            "Apologetic & accountable",
            "Firm boundary",
        ),
    ),
    BUSINESS(
        id = "business",
        label = "Business & Negotiations",
        shortLabel = "Business",
        description = "Deals, vendors, partnerships, and pricing.",
        icon = Icons.Outlined.BusinessCenter,
        defaultTone = "Confident & strategic",
        tonePresets = listOf(
            "Confident & strategic",
            "Warm but firm",
            "Value-focused",
            "Negotiation pushback",
            "Conciliatory",
            "Executive brief",
        ),
    ),
    EMAIL(
        id = "email",
        label = "Formal & Casual Emails",
        shortLabel = "Email",
        description = "Structured emails with the right level of polish.",
        icon = Icons.Outlined.Email,
        defaultTone = "Professional & polished",
        tonePresets = listOf(
            "Professional & polished",
            "Formal",
            "Friendly & casual",
            "Persuasive",
            "Concise follow-up",
            "Warm appreciation",
        ),
    ),
    FLIRTATIOUS(
        id = "flirtatious",
        label = "Flirtatious / Dating",
        shortLabel = "Dating",
        description = "Playful, respectful, and genuinely you.",
        icon = Icons.Outlined.FavoriteBorder,
        defaultTone = "Spontaneous",
        tonePresets = listOf(
            "Spontaneous",
            "Nairobi banter",
            "Playful & warm",
            "Witty & light",
            "Confident & direct",
            "Sweet & sincere",
            "Low-key & chill",
            "Bold flirt",
        ),
    );

    companion object {
        fun fromId(id: String?): ConversationMode =
            entries.firstOrNull { it.id == id } ?: PROFESSIONAL
    }
}
