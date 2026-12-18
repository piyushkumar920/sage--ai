package com.example.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.DailyQuizRecordEntity
import com.example.data.local.TopicProgressEntity
import com.example.data.mission.DailyMissionEntity
import com.example.data.mission.MissionTask
import com.example.data.roadmap.DevRoadmapDetail
import com.example.data.roadmap.DevRoadmapNode
import com.example.data.studytools.AcademicContext
import com.example.data.studytools.StudyToolType
import com.example.ui.components.AmbientGlowBackground
import com.example.ui.components.GlassButton
import com.example.ui.components.GlassButtonVariant
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassLevel
import com.example.ui.theme.SageGlassBorder
import com.example.ui.theme.SageGlassBorderGlow
import com.example.ui.theme.SageGlassL1
import com.example.ui.theme.SageGlassL2
import com.example.ui.theme.SageGold
import com.example.ui.theme.SagePrimary
import com.example.ui.theme.SagePrimaryLight
import com.example.ui.theme.SagePrimaryStart
import com.example.ui.theme.SageRaisedSurface
import com.example.ui.theme.SageSuccess
import com.example.ui.theme.SageTextMuted
import com.example.ui.theme.SageTextPrimary
import com.example.ui.theme.SageTextSecondary

private data class HomeStudyToolShortcut(
    val toolType: StudyToolType,
    val label: String,
    val icon: ImageVector
)

@Suppress("UNUSED_PARAMETER")
@Composable
fun HomeScreen(
    streakDays: Int,
    activeRoadmapDetail: DevRoadmapDetail?,
    progressList: List<TopicProgressEntity>,
    todayDailyQuiz: DailyQuizRecordEntity?,
    todayDailyMission: DailyMissionEntity? = null,
    academicProfile: com.example.data.profile.AcademicProfile? = null,
    onOpenAcademicProfileDialog: () -> Unit = {},
    onOpenRoadmap: (String) -> Unit,
    onContinueLearning: (DevRoadmapNode) -> Unit,
    onOpenDailyQuiz: () -> Unit,
    onStartNextTopic: (DevRoadmapNode) -> Unit,
    onExploreRoadmaps: () -> Unit,
    onStartDailyMission: (DailyMissionEntity) -> Unit = {},
    onStartFiveMinuteFocus: (DailyMissionEntity) -> Unit = {},
    onToggleDailyMissionTask: (taskId: String) -> Unit = {},
    onDailyMissionTaskAction: (task: MissionTask, context: AcademicContext) -> Unit = { _, _ -> },
    onReviewDailyMission: (DailyMissionEntity) -> Unit = {},
    isAiConnected: Boolean = true,
    onOpenDiagnostics: () -> Unit = {},
    onOpenStudyTools: () -> Unit = {},
    onOpenStudyTool: (StudyToolType) -> Unit = { onOpenStudyTools() },
    onOpenFocusMode: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val roadmapDetail = activeRoadmapDetail
    val roadmapTitle = roadmapDetail?.title ?: (academicProfile?.let { "${it.departmentName} - Semester ${it.semester}" } ?: "Official Academic Curriculum")
    val roadmapIcon = roadmapDetail?.icon ?: "🎓"
    val roadmapId = roadmapDetail?.id ?: ""

    val statusMap = remember(progressList) {
        progressList.associate { it.nodeId to it.status }
    }

    val totalNodes = roadmapDetail?.nodes?.size ?: 5
    val completedCount = progressList.count { it.status == "COMPLETED" }
    val percentComplete = if (totalNodes > 0) (completedCount * 100) / totalNodes else 0

    val animatedProgress by animateFloatAsState(
        targetValue = percentComplete / 100f,
        animationSpec = tween(750, easing = FastOutSlowInEasing),
        label = "home_progress_bar"
    )

    // Current Topic (in progress or first uncompleted)
    val currentTopicNode = remember(roadmapDetail, progressList) {
        roadmapDetail?.nodes?.find { statusMap[it.id] == "IN_PROGRESS" }
            ?: roadmapDetail?.nodes?.find { statusMap[it.id] == "NEEDS_REVIEW" }
            ?: roadmapDetail?.nodes?.find { statusMap[it.id] != "COMPLETED" }
            ?: roadmapDetail?.nodes?.firstOrNull()
    }

    // Recommended Next Topic (uncompleted after current)
    val recommendedNextNode = remember(roadmapDetail, progressList, currentTopicNode) {
        roadmapDetail?.nodes?.find { node ->
            node.id != currentTopicNode?.id && (statusMap[node.id] == null || statusMap[node.id] == "NOT_STARTED")
        } ?: roadmapDetail?.nodes?.getOrNull(1)
    }

    AmbientGlowBackground(modifier = modifier) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header with Streak
            item {
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "WELCOME BACK",
                            color = SagePrimaryLight,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                        Text(
                            text = "Sage AI Learning",
                            color = SageTextPrimary,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    // 🔥 Current Streak Badge
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(SageGlassL2)
                            .border(
                                1.dp,
                                Brush.linearGradient(
                                    listOf(
                                        Color.White.copy(alpha = 0.3f),
                                        SageGold.copy(alpha = 0.6f)
                                    )
                                ),
                                RoundedCornerShape(20.dp)
                            )
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("home_streak_badge")
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.LocalFireDepartment,
                                contentDescription = "Streak",
                                tint = SageGold,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "$streakDays Day Streak",
                                color = SageGold,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Academic Profile Card (matches reference compact button + inline offline pill placement)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "ACADEMIC PROFILE",
                        color = SagePrimaryLight,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )

                    if (academicProfile == null) {
                        GlassCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("academic_profile_setup_prompt_card"),
                            level = GlassLevel.L2,
                            shape = RoundedCornerShape(18.dp),
                            glowColor = SagePrimaryLight.copy(alpha = 0.35f),
                            borderColor = SagePrimaryLight.copy(alpha = 0.5f),
                            onClick = onOpenAcademicProfileDialog
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(
                                            Brush.linearGradient(
                                                listOf(SagePrimaryStart, SagePrimary)
                                            )
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.School,
                                        contentDescription = "Academic Profile",
                                        tint = Color.White,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "Set Up Academic Profile",
                                        color = SageTextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp
                                    )
                                    Text(
                                        text = "Choose Department & Semester to personalize syllabus",
                                        color = SageTextSecondary,
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp
                                    )
                                    if (!isAiConnected) {
                                        Box(
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(SageGold.copy(alpha = 0.14f))
                                                .border(1.dp, SageGold.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                                .clickable { onOpenDiagnostics() }
                                                .padding(horizontal = 10.dp, vertical = 5.dp)
                                                .testTag("ai_offline_notice_card")
                                        ) {
                                            Text(
                                                text = "• Offline Mode Active",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = SageGold
                                            )
                                        }
                                    }
                                }
                                Button(
                                    onClick = onOpenAcademicProfileDialog,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = SagePrimary),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("setup_profile_button")
                                ) {
                                    Text("Set Up", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    } else {
                        GlassCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("home_active_academic_profile_chip"),
                            level = GlassLevel.L1,
                            shape = RoundedCornerShape(18.dp),
                            borderColor = SageGlassBorder,
                            onClick = onOpenAcademicProfileDialog
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = "${academicProfile.departmentName} • Sem ${academicProfile.semester}",
                                        color = SageTextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${academicProfile.programmeName} (${academicProfile.regulation})",
                                        color = SageTextMuted,
                                        fontSize = 11.sp
                                    )
                                    if (!isAiConnected) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Box(
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(SageGold.copy(alpha = 0.14f))
                                                .border(1.dp, SageGold.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                                .clickable { onOpenDiagnostics() }
                                                .padding(horizontal = 10.dp, vertical = 5.dp)
                                                .testTag("ai_offline_notice_card")
                                        ) {
                                            Text(
                                                text = "• Offline Mode Active",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = SageGold
                                            )
                                        }
                                    }
                                }
                                GlassButton(
                                    text = "Change",
                                    onClick = onOpenAcademicProfileDialog,
                                    variant = GlassButtonVariant.Secondary,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("setup_profile_button")
                                )
                            }
                        }
                    }
                }
            }

            // Sage Study Tools Section (horizontal row of compact tool buttons matching reference)
            item {
                val studyToolShortcuts = remember {
                    listOf(
                        HomeStudyToolShortcut(StudyToolType.SCAN_AND_SOLVE, "Scan & Solve", Icons.Default.CenterFocusStrong),
                        HomeStudyToolShortcut(StudyToolType.GENERATE_NOTES, "Notes", Icons.Default.EditNote),
                        HomeStudyToolShortcut(StudyToolType.FLASHCARDS, "Flashcards", Icons.Default.Style),
                        HomeStudyToolShortcut(StudyToolType.MIND_MAP, "Mind Maps", Icons.Default.AccountTree),
                        HomeStudyToolShortcut(StudyToolType.FORMULA_SHEET, "Formula Sheets", Icons.Default.Science)
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = "Study Tools",
                                tint = SagePrimaryLight,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "SAGE STUDY TOOLS",
                                color = SagePrimaryLight,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(SageGlassL2)
                                .border(1.dp, SageGlassBorder, RoundedCornerShape(10.dp))
                                .clickable { onOpenStudyTools() }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "${studyToolShortcuts.size} TOOLS",
                                color = SageTextSecondary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.6.sp
                            )
                        }
                    }

                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_study_tools_banner_card"),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(studyToolShortcuts, key = { it.toolType.id }) { shortcut ->
                            GlassCard(
                                modifier = Modifier
                                    .width(92.dp)
                                    .heightIn(min = 88.dp)
                                    .testTag("study_tool_tile_${shortcut.toolType.id}"),
                                level = GlassLevel.L1,
                                shape = RoundedCornerShape(16.dp),
                                borderColor = SageGlassBorder,
                                onClick = { onOpenStudyTool(shortcut.toolType) }
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 14.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = shortcut.icon,
                                        contentDescription = shortcut.label,
                                        tint = SagePrimaryLight,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Text(
                                        text = shortcut.label,
                                        color = SageTextPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        textAlign = TextAlign.Center,
                                        lineHeight = 14.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Focus Mode Feature Card (full-width primary action button inside card matching reference)
            item {
                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_focus_mode_banner_card"),
                    level = GlassLevel.L2,
                    shape = RoundedCornerShape(18.dp),
                    glowColor = SageGold.copy(alpha = 0.2f),
                    borderColor = SageGold.copy(alpha = 0.35f),
                    onClick = onOpenFocusMode
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.TrackChanges,
                                    contentDescription = "Focus Mode",
                                    tint = SageGold,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "FOCUS MODE",
                                    color = SageTextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    letterSpacing = 1.sp
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(SageGold.copy(alpha = 0.2f))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = "DISTRACTION-FREE",
                                    color = SageGold,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Focus Mode",
                                color = SageTextPrimary,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 16.sp
                            )
                            Text(
                                text = "Curriculum-grounded learning sessions with timer & checkpoints",
                                color = SageTextSecondary,
                                fontSize = 12.sp,
                                lineHeight = 16.sp
                            )
                        }

                        GlassButton(
                            text = "Enter Focus Mode",
                            onClick = onOpenFocusMode,
                            icon = Icons.Default.Timer,
                            variant = GlassButtonVariant.Primary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("enter_focus_mode_button"),
                            shape = RoundedCornerShape(14.dp)
                        )
                    }
                }
            }

            // Section 1: CURRENT ROADMAP / OFFICIAL CURRICULUM CARD (side-by-side buttons)
            item {
                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_current_roadmap_card"),
                    level = GlassLevel.L2,
                    shape = RoundedCornerShape(22.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val isCurriculum = roadmapId.startsWith("curriculum_")
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = if (isCurriculum) "OFFICIAL CURRICULUM" else "CURRENT ROADMAP",
                                    color = if (isCurriculum) SageGold else SagePrimaryLight,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.sp
                                )
                                if (isCurriculum) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(SageSuccess.copy(alpha = 0.2f))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "SYLLABUS",
                                            color = SageSuccess,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(SageGlassL1)
                                    .border(1.dp, SageSuccess.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = "$percentComplete% Complete",
                                    color = SageSuccess,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(SageGlassL1)
                                    .border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(text = roadmapIcon, fontSize = 24.sp)
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = roadmapTitle,
                                    color = SageTextPrimary,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "$completedCount of $totalNodes topics completed",
                                    color = SageTextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        }

                        LinearProgressIndicator(
                            progress = { animatedProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = SagePrimary,
                            trackColor = SageRaisedSurface
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            GlassButton(
                                text = "View Roadmap",
                                onClick = { onOpenRoadmap(roadmapId) },
                                icon = Icons.Default.Map,
                                variant = GlassButtonVariant.Primary,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("view_roadmap_button"),
                                shape = RoundedCornerShape(12.dp)
                            )

                            GlassButton(
                                text = "Browse Paths",
                                onClick = onExploreRoadmaps,
                                variant = GlassButtonVariant.Secondary,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("switch_roadmap_button"),
                                shape = RoundedCornerShape(12.dp)
                            )
                        }
                    }
                }
            }

            // Section 2: CONTINUE LEARNING CARD (full-width action button)
            if (currentTopicNode != null) {
                item {
                    GlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_continue_learning_card"),
                        level = GlassLevel.L3,
                        glowColor = SagePrimaryLight,
                        shape = RoundedCornerShape(22.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "CONTINUE LEARNING",
                                    color = SageGold,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.sp
                                )
                                Text(
                                    text = currentTopicNode.category.uppercase(),
                                    color = SageTextMuted,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(CircleShape)
                                        .background(
                                            Brush.linearGradient(
                                                listOf(
                                                    SagePrimaryStart.copy(alpha = 0.5f),
                                                    SagePrimary.copy(alpha = 0.3f)
                                                )
                                            )
                                        )
                                        .border(1.dp, SageGlassBorderGlow, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(text = currentTopicNode.icon, fontSize = 22.sp)
                                }

                                Spacer(modifier = Modifier.width(14.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = currentTopicNode.title,
                                        color = SageTextPrimary,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = currentTopicNode.description.ifBlank { "Core module in $roadmapTitle" },
                                        color = SageTextSecondary,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            GlassButton(
                                text = "Continue Learning with Sage AI",
                                onClick = { onContinueLearning(currentTopicNode) },
                                icon = Icons.Default.PlayArrow,
                                variant = GlassButtonVariant.Primary,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("continue_learning_button"),
                                shape = RoundedCornerShape(14.dp)
                            )
                        }
                    }
                }
            }

            // Section 3: RECOMMENDED NEXT TOPIC (horizontal row with compact right-aligned Start button matching reference)
            if (recommendedNextNode != null) {
                item {
                    GlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_recommended_next_card"),
                        level = GlassLevel.L2,
                        shape = RoundedCornerShape(22.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "RECOMMENDED NEXT",
                                    color = SageTextMuted,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.sp
                                )
                                Text(
                                    text = "Prerequisite Ready",
                                    color = SageSuccess,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(SageGlassL1)
                                        .border(1.dp, Color.White.copy(alpha = 0.1f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(text = recommendedNextNode.icon, fontSize = 20.sp)
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = recommendedNextNode.title,
                                        color = SageTextPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = recommendedNextNode.description.ifBlank { "Subsequent concept in $roadmapTitle" },
                                        color = SageTextSecondary,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                GlassButton(
                                    text = "Start Topic",
                                    onClick = { onStartNextTopic(recommendedNextNode) },
                                    icon = Icons.AutoMirrored.Filled.ArrowForward,
                                    variant = GlassButtonVariant.Secondary,
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("start_recommended_topic_button"),
                                    shape = RoundedCornerShape(12.dp)
                                )
                            }
                        }
                    }
                }
            }

            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp, bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "This app is built by Piyush Kumar",
                        color = SageTextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "CSE (AI/ML)",
                        color = SageTextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Normal
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(84.dp))
            }
        }
    }
}
