package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DesignServices
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.AgentMode
import com.example.ui.theme.ProggyaTheme

private data class StarterPrompt(
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val prompt: String?,
    val targetMode: AgentMode? = null,
    val opensAttachment: Boolean = false,
)

private val StarterPrompts = listOf(
    StarterPrompt(
        icon = Icons.Outlined.DesignServices,
        title = "অ্যাপ ও ওয়েব ডিজাইন",
        subtitle = "লাইভ প্রিভিউসহ UI তৈরি",
        prompt = "একটি আধুনিক বাংলা ফুড ডেলিভারি মোবাইল অ্যাপের ইন্টারঅ্যাক্টিভ ডিজাইন তৈরি করো যাতে মেনু, কার্ট, ফিল্টার ও বটম নেভিগেশন থাকে।",
        targetMode = AgentMode.DESIGN,
    ),
    StarterPrompt(
        icon = Icons.Outlined.Public,
        title = "লাইভ ইন্টারনেট বিশ্লেষণ",
        subtitle = "ওয়েব সার্চ ও তথ্যসূত্রসহ",
        prompt = "ইন্টারনেট থেকে সাম্প্রতিক AI ও মোবাইল অ্যাপ ডিজাইনের সেরা ৫টি ট্রেন্ড খুঁজে বিশ্লেষণ করে বাংলায় বলো।",
        targetMode = AgentMode.DEEP_SOLVE,
    ),
    StarterPrompt(
        icon = Icons.Outlined.DocumentScanner,
        title = "ছবি বা ফাইল বিশ্লেষণ",
        subtitle = "PDF, কোড বা ছবি আপলোড করুন",
        prompt = null,
        opensAttachment = true,
    ),
    StarterPrompt(
        icon = Icons.Outlined.Psychology,
        title = "জটিল সমস্যা ও স্ব-যাচাই",
        subtitle = "ভুল হলে আবার চেষ্টা করে সমাধান",
        prompt = "আমার জন্য একটি অনলাইন ই-কমার্স ব্যবসার সম্পূর্ণ ওয়েবসাইট পরিকল্পনা ও মাসিক বাজেট হিসাব তৈরি করো এবং নিজেই যাচাই করে নিশ্চিত করো।",
        targetMode = AgentMode.DEEP_SOLVE,
    ),
)

@Composable
fun WelcomeEmptyState(
    onStarterPromptClick: (String, AgentMode?) -> Unit,
    onOpenAttachments: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_proggya_hero_1798299727538)
    } else {
        null
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(modifier = Modifier.height(6.dp))

        AsyncImage(
            model = R.drawable.img_proggya_hero_1798299727538,
            contentDescription = stringResource(R.string.cd_hero_orb),
            placeholder = previewPainter,
            error = previewPainter,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(152.dp)
                .clip(CircleShape),
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "স্বাগতম, আমি প্রজ্ঞা AI",
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "ইন্টারনেট অনুসন্ধান, স্ব-যাচাই, বহুভাষী ভয়েস চ্যাট ও লাইভ অ্যাপ/ওয়েবসাইট ডিজাইন — সব এক জায়গায়।",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CapabilityBadge("লাইভ ওয়েব", MaterialTheme.colorScheme.primary)
            CapabilityBadge("অ্যাপ/ওয়েব ডিজাইন", ProggyaTheme.extended.verified)
            CapabilityBadge("ভয়েস ও ফাইল", ProggyaTheme.extended.retryAmber)
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StarterPrompts.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    pair.forEach { starter ->
                        StarterCard(
                            starter = starter,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("starter_card_${starter.title}"),
                            onClick = {
                                if (starter.opensAttachment) {
                                    onOpenAttachments()
                                } else {
                                    starter.prompt?.let { onStarterPromptClick(it, starter.targetMode) }
                                }
                            },
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
    }
}

@Composable
private fun CapabilityBadge(label: String, color: Color) {
    Surface(
        shape = CircleShape,
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = color,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun StarterCard(
    starter: StarterPrompt,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.8f),
                modifier = Modifier.size(34.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = starter.icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = starter.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                )
                Text(
                    text = starter.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                )
            }
        }
    }
}
