package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.curriculum.CurriculumCourse
import com.example.data.curriculum.CurriculumDepartment
import com.example.data.curriculum.CurriculumModule
import com.example.data.curriculum.CurriculumRepository
import com.example.data.local.TopicEntity
import com.example.data.studytools.AcademicContext
import com.example.ui.components.ModeSelector
import com.example.ui.theme.SageAccent
import com.example.ui.theme.SageAccentDark
import com.example.ui.theme.SageBackground
import com.example.ui.theme.SageCardBorder
import com.example.ui.theme.SageError
import com.example.ui.theme.SageGold
import com.example.ui.theme.SagePrimary
import com.example.ui.theme.SagePrimaryLight
import com.example.ui.theme.SagePrimaryStart
import com.example.ui.theme.SageRaisedSurface
import com.example.ui.theme.SageSuccess
import com.example.ui.theme.SageSurface
import com.example.ui.theme.SageTextMuted
import com.example.ui.theme.SageTextPrimary
import com.example.ui.theme.SageTextSecondary

enum class TopicSelectorTab {
    CURRICULUM,
    CHAT_TOPICS
}

@Composable
fun CurriculumTopicSelectorDialog(
    curriculumRepository: CurriculumRepository,
    allTopics: List<TopicEntity>,
    activeTopicId: Long,
    activeAcademicContext: AcademicContext?,
    onSelectCurriculumTopic: (course: CurriculumCourse, module: CurriculumModule, specificTopic: String?) -> Unit,
    onSelectExistingTopic: (TopicEntity) -> Unit,
    onCreateCustomTopic: (title: String, mode: String) -> Unit,
    onDeleteTopic: (TopicEntity) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedTab by remember { mutableStateOf(TopicSelectorTab.CURRICULUM) }
    var searchQuery by remember { mutableStateOf("") }
    val allDepartments = remember { curriculumRepository.getAllDepartments() }
    var selectedDeptId by remember {
        mutableStateOf(
            activeAcademicContext?.department?.let { deptName ->
                allDepartments.find {
                    it.name.equals(deptName, ignoreCase = true) ||
                        it.shortName.equals(deptName, ignoreCase = true)
                }?.id
            } ?: allDepartments.firstOrNull()?.id ?: "cse_aiml"
        )
    }
    var selectedSemester by remember {
        mutableIntStateOf(activeAcademicContext?.semester ?: 3)
    }

    var expandedCourseId by remember { mutableStateOf<String?>(activeAcademicContext?.courseCode) }
    var isCreatingCustom by remember { mutableStateOf(false) }
    var customTitle by remember { mutableStateOf("") }
    var customMode by remember { mutableStateOf("NORMAL") }

    var dialogEntered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { dialogEntered = true }

    val dialogScale by animateFloatAsState(
        targetValue = if (dialogEntered) 1f else 0.96f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 520f),
        label = "dialog_scale"
    )
    val dialogAlpha by animateFloatAsState(
        targetValue = if (dialogEntered) 1f else 0f,
        animationSpec = tween(180, easing = FastOutSlowInEasing),
        label = "dialog_alpha"
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = true
        )
    ) {
        // Full-screen dim backdrop that respects system bars, display cutouts, and IME
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            // Dedicated dim scrim behind the dialog surface
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xC204040A))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
            )

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                val heightFraction = if (maxHeight < 480.dp) 1f else 0.92f

                // Opaque dark surface isolates dialog content completely from underlying screen
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 560.dp)
                        .fillMaxHeight(heightFraction)
                        .graphicsLayer {
                            scaleX = dialogScale
                            scaleY = dialogScale
                            alpha = dialogAlpha
                        }
                        .pointerInput(Unit) {
                            detectTapGestures {}
                        }
                        .testTag("curriculum_topic_selector_dialog"),
                    shape = RoundedCornerShape(24.dp),
                    color = SageSurface,
                    contentColor = SageTextPrimary,
                    border = BorderStroke(1.dp, SageCardBorder),
                    shadowElevation = 24.dp
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize()
                    ) {
                        // 1. Header Bar
                        TopicSelectorHeader(onDismiss = onDismiss)

                        HorizontalDivider(
                            thickness = 1.dp,
                            color = SageCardBorder
                        )

                        // 2. Segmented Tab Switcher
                        TopicSelectorTabs(
                            selectedTab = selectedTab,
                            onSelectTab = {
                                selectedTab = it
                                if (it == TopicSelectorTab.CURRICULUM) {
                                    isCreatingCustom = false
                                }
                            },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                        )

                        // 3. Body Content
                        if (selectedTab == TopicSelectorTab.CURRICULUM) {
                            CurriculumSyllabusContent(
                                curriculumRepository = curriculumRepository,
                                allDepartments = allDepartments,
                                selectedDeptId = selectedDeptId,
                                selectedSemester = selectedSemester,
                                searchQuery = searchQuery,
                                expandedCourseId = expandedCourseId,
                                activeAcademicContext = activeAcademicContext,
                                onSearchQueryChange = { searchQuery = it },
                                onSelectDepartment = { dept ->
                                    selectedDeptId = dept.id
                                    if (selectedSemester !in dept.availableSemesters) {
                                        selectedSemester = dept.availableSemesters.firstOrNull() ?: 1
                                    }
                                    expandedCourseId = null
                                },
                                onSelectSemester = { sem ->
                                    selectedSemester = sem
                                    expandedCourseId = null
                                },
                                onToggleCourseExpand = { courseCode ->
                                    expandedCourseId = if (expandedCourseId == courseCode) null else courseCode
                                },
                                onSelectCurriculumTopic = { course, module, specificTopic ->
                                    onSelectCurriculumTopic(course, module, specificTopic)
                                    onDismiss()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                            )
                        } else {
                            CustomTopicsContent(
                                allTopics = allTopics,
                                activeTopicId = activeTopicId,
                                isCreatingCustom = isCreatingCustom,
                                customTitle = customTitle,
                                customMode = customMode,
                                onStartCreate = { isCreatingCustom = true },
                                onCancelCreate = { isCreatingCustom = false },
                                onCustomTitleChange = { customTitle = it },
                                onCustomModeChange = { customMode = it },
                                onSubmitCreate = {
                                    if (customTitle.isNotBlank()) {
                                        onCreateCustomTopic(customTitle.trim(), customMode)
                                        onDismiss()
                                    }
                                },
                                onSelectExistingTopic = { topic ->
                                    onSelectExistingTopic(topic)
                                    onDismiss()
                                },
                                onDeleteTopic = onDeleteTopic,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TopicSelectorHeader(
    onDismiss: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(SageSurface)
            .padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 14.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .padding(top = 2.dp)
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(
                    Brush.linearGradient(
                        listOf(SagePrimaryStart, SagePrimary)
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.MenuBook,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "Select Study Topic",
                color = SageTextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 19.sp,
                lineHeight = 24.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Browse curriculum syllabus or switch to custom topics",
                color = SageTextMuted,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        IconButton(
            onClick = onDismiss,
            modifier = Modifier
                .size(48.dp)
                .testTag("close_topic_selector_button")
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(SageRaisedSurface)
                    .border(1.dp, SageCardBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close",
                    tint = SageTextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun TopicSelectorTabs(
    selectedTab: TopicSelectorTab,
    onSelectTab: (TopicSelectorTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SageBackground)
            .border(1.dp, SageCardBorder, RoundedCornerShape(14.dp))
            .padding(4.dp)
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val isCurriculum = selectedTab == TopicSelectorTab.CURRICULUM
        val isCustom = selectedTab == TopicSelectorTab.CHAT_TOPICS

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .heightIn(min = 42.dp)
                .clip(RoundedCornerShape(10.dp))
                .then(
                    if (isCurriculum) {
                        Modifier.background(
                            Brush.horizontalGradient(listOf(SagePrimaryStart, SagePrimary))
                        )
                    } else {
                        Modifier.background(Color.Transparent)
                    }
                )
                .clickable { onSelectTab(TopicSelectorTab.CURRICULUM) }
                .padding(horizontal = 4.dp, vertical = 10.dp)
                .testTag("tab_curriculum_syllabus"),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.School,
                    contentDescription = null,
                    tint = if (isCurriculum) Color.White else SageTextMuted,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "Curriculum Syllabus",
                    color = if (isCurriculum) Color.White else SageTextSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                    fontWeight = if (isCurriculum) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .heightIn(min = 42.dp)
                .clip(RoundedCornerShape(10.dp))
                .then(
                    if (isCustom) {
                        Modifier.background(
                            Brush.horizontalGradient(listOf(SagePrimaryStart, SagePrimary))
                        )
                    } else {
                        Modifier.background(Color.Transparent)
                    }
                )
                .clickable { onSelectTab(TopicSelectorTab.CHAT_TOPICS) }
                .padding(horizontal = 4.dp, vertical = 10.dp)
                .testTag("tab_custom_topics"),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = if (isCustom) Color.White else SageTextMuted,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "Custom Topics",
                    color = if (isCustom) Color.White else SageTextSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                    fontWeight = if (isCustom) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun CurriculumSyllabusContent(
    curriculumRepository: CurriculumRepository,
    allDepartments: List<CurriculumDepartment>,
    selectedDeptId: String,
    selectedSemester: Int,
    searchQuery: String,
    expandedCourseId: String?,
    activeAcademicContext: AcademicContext?,
    onSearchQueryChange: (String) -> Unit,
    onSelectDepartment: (CurriculumDepartment) -> Unit,
    onSelectSemester: (Int) -> Unit,
    onToggleCourseExpand: (String) -> Unit,
    onSelectCurriculumTopic: (course: CurriculumCourse, module: CurriculumModule, specificTopic: String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val selectedDept = remember(selectedDeptId, allDepartments) {
        allDepartments.find { it.id == selectedDeptId }
    }
    val semesters = selectedDept?.availableSemesters ?: listOf(1, 2, 3, 4, 5, 6, 7, 8)

    val courses = remember(searchQuery, selectedDeptId, selectedSemester) {
        if (searchQuery.isNotBlank()) {
            curriculumRepository.searchCourses(searchQuery)
        } else {
            curriculumRepository.getCoursesForSemester(selectedDeptId, selectedSemester)
        }
    }

    Column(modifier = modifier) {
        // Pinned Search Input — natural Material 3 height so text never clips or overlaps
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            textStyle = LocalTextStyle.current.copy(
                color = SageTextPrimary,
                fontSize = 14.sp,
                lineHeight = 20.sp
            ),
            placeholder = {
                Text(
                    text = "Search course or topic",
                    color = SageTextMuted,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Search",
                    tint = SagePrimaryLight,
                    modifier = Modifier.size(20.dp)
                )
            },
            trailingIcon = {
                if (searchQuery.isNotBlank()) {
                    IconButton(onClick = { onSearchQueryChange("") }) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Clear search",
                            tint = SageTextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .testTag("curriculum_search_input"),
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = SagePrimary,
                unfocusedBorderColor = SageCardBorder,
                focusedTextColor = SageTextPrimary,
                unfocusedTextColor = SageTextPrimary,
                cursorColor = SagePrimaryLight,
                focusedContainerColor = SageRaisedSurface,
                unfocusedContainerColor = SageRaisedSurface
            ),
            singleLine = true
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Single vertical scroll container for filters + courses (prevents keyboard/small-screen overflow)
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .testTag("curriculum_courses_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (searchQuery.isBlank()) {
                // Department Filter Row
                item(key = "department_filters") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "DEPARTMENT",
                            color = SageTextMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("department_filter_row")
                        ) {
                            items(allDepartments, key = { it.id }) { dept ->
                                val isSelected = dept.id == selectedDeptId
                                Box(
                                    modifier = Modifier
                                        .heightIn(min = 38.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .then(
                                            if (isSelected) {
                                                Modifier
                                                    .background(
                                                        Brush.horizontalGradient(
                                                            listOf(SagePrimaryStart, SagePrimary)
                                                        )
                                                    )
                                                    .border(1.dp, SagePrimaryLight, RoundedCornerShape(12.dp))
                                            } else {
                                                Modifier
                                                    .background(SageRaisedSurface)
                                                    .border(1.dp, SageCardBorder, RoundedCornerShape(12.dp))
                                            }
                                        )
                                        .clickable { onSelectDepartment(dept) }
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                        .testTag("dept_chip_${dept.id}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(text = dept.icon, fontSize = 13.sp)
                                        Text(
                                            text = dept.shortName,
                                            color = if (isSelected) Color.White else SageTextSecondary,
                                            fontSize = 12.sp,
                                            lineHeight = 16.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Semester Filter Row
                item(key = "semester_filters") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "SEMESTER",
                            color = SageTextMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("semester_filter_row")
                        ) {
                            items(semesters, key = { it }) { sem ->
                                val isSelected = sem == selectedSemester
                                Box(
                                    modifier = Modifier
                                        .heightIn(min = 36.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .then(
                                            if (isSelected) {
                                                Modifier
                                                    .background(
                                                        Brush.horizontalGradient(
                                                            listOf(SageAccentDark, SageAccent)
                                                        )
                                                    )
                                                    .border(1.dp, SageAccent, RoundedCornerShape(10.dp))
                                            } else {
                                                Modifier
                                                    .background(SageRaisedSurface)
                                                    .border(1.dp, SageCardBorder, RoundedCornerShape(10.dp))
                                            }
                                        )
                                        .clickable { onSelectSemester(sem) }
                                        .padding(horizontal = 12.dp, vertical = 7.dp)
                                        .testTag("sem_chip_$sem"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Semester $sem",
                                        color = if (isSelected) Color.White else SageTextSecondary,
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Section Header
            item(key = "courses_section_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (searchQuery.isNotBlank()) "SEARCH RESULTS" else "COURSES",
                        color = SagePrimaryLight,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                    Text(
                        text = "${courses.size} ${if (courses.size == 1) "course" else "courses"}",
                        color = SageTextMuted,
                        fontSize = 12.sp
                    )
                }
            }

            if (courses.isEmpty()) {
                item(key = "empty_courses") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = SageRaisedSurface,
                        border = BorderStroke(1.dp, SageCardBorder)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = if (searchQuery.isNotBlank()) {
                                    "No curriculum topics matching \"$searchQuery\""
                                } else {
                                    "No courses found for Semester $selectedSemester"
                                },
                                color = SageTextSecondary,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = if (searchQuery.isNotBlank()) {
                                    "Try another course code, subject name, or keyword."
                                } else {
                                    "Select a different semester or department above."
                                },
                                color = SageTextMuted,
                                fontSize = 12.sp,
                                lineHeight = 17.sp
                            )
                        }
                    }
                }
            } else {
                items(courses, key = { it.id }) { course ->
                    val isExpanded = expandedCourseId == course.code || searchQuery.isNotBlank()
                    val isCurrentCourse = activeAcademicContext?.courseCode == course.code

                    CurriculumCourseCard(
                        course = course,
                        isExpanded = isExpanded,
                        isCurrentCourse = isCurrentCourse,
                        activeModuleTitle = activeAcademicContext?.module,
                        onToggleExpand = { onToggleCourseExpand(course.code) },
                        onSelectModule = { module ->
                            onSelectCurriculumTopic(course, module, null)
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CurriculumCourseCard(
    course: CurriculumCourse,
    isExpanded: Boolean,
    isCurrentCourse: Boolean,
    activeModuleTitle: String?,
    onToggleExpand: () -> Unit,
    onSelectModule: (CurriculumModule) -> Unit
) {
    val cardBorderColor = when {
        isCurrentCourse -> SagePrimary
        isExpanded -> SagePrimaryLight.copy(alpha = 0.7f)
        else -> SageCardBorder
    }

    val supportingSummary = remember(course) {
        buildList {
            if (course.modules.isNotEmpty()) {
                add("${course.modules.size} ${if (course.modules.size == 1) "module" else "modules"}")
            }
            if (course.credits.isNotBlank()) {
                add("${course.credits} Credits")
            }
            if (course.courseType.isNotBlank()) {
                add(course.courseType.replaceFirstChar { it.uppercase() })
            }
        }.joinToString(" • ")
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("course_card_${course.code}"),
        shape = RoundedCornerShape(16.dp),
        color = SageRaisedSurface,
        contentColor = SageTextPrimary,
        border = BorderStroke(1.dp, cardBorderColor)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Course Header Area — content-driven height, no overlap with expand control
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(14.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Predictable Metadata Row (wraps cleanly on narrow screens)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(SagePrimaryStart.copy(alpha = 0.4f))
                                .border(1.dp, SagePrimary.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = course.code,
                                color = SagePrimaryLight,
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(SageBackground)
                                .border(1.dp, SageCardBorder, RoundedCornerShape(6.dp))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "Sem ${course.semester}",
                                color = SageTextSecondary,
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                        }

                        if (course.category.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(SageAccentDark.copy(alpha = 0.45f))
                                    .border(1.dp, SageAccent.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = course.category,
                                    color = Color(0xFF93C5FD),
                                    fontSize = 11.sp,
                                    lineHeight = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (isCurrentCourse) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(SageSuccess.copy(alpha = 0.2f))
                                    .border(1.dp, SageSuccess.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = "Current",
                                    color = SageSuccess,
                                    fontSize = 11.sp,
                                    lineHeight = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    // Subject Title (wraps naturally without clipping)
                    Text(
                        text = course.title,
                        color = SageTextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        lineHeight = 21.sp
                    )

                    // Supporting Information
                    if (supportingSummary.isNotBlank()) {
                        Text(
                            text = supportingSummary,
                            color = SageTextMuted,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }
                }

                // Expand / Collapse Control (dedicated slot, never overlaps text)
                IconButton(
                    onClick = onToggleExpand,
                    modifier = Modifier
                        .size(44.dp)
                        .testTag("course_expand_${course.code}")
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isExpanded) SagePrimaryStart.copy(alpha = 0.4f) else SageBackground)
                            .border(
                                1.dp,
                                if (isExpanded) SagePrimary else SageCardBorder,
                                RoundedCornerShape(10.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = if (isExpanded) "Collapse ${course.title}" else "Expand ${course.title}",
                            tint = if (isExpanded) SagePrimaryLight else SageTextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Expanded Syllabus Modules
            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = SageCardBorder,
                        modifier = Modifier.padding(horizontal = 14.dp)
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (course.modules.isEmpty()) {
                            Text(
                                text = "Syllabus modules are not listed for this course.",
                                color = SageTextMuted,
                                fontSize = 12.sp,
                                lineHeight = 17.sp
                            )
                        } else {
                            course.modules.forEach { module ->
                                val isCurrentModule = isCurrentCourse && activeModuleTitle == module.title

                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("module_item_${module.id}"),
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isCurrentModule) com.example.ui.theme.SageUserBubble else SageBackground,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isCurrentModule) SagePrimary else SageCardBorder
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onSelectModule(module) }
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = module.title,
                                                color = SageTextPrimary,
                                                fontSize = 13.sp,
                                                lineHeight = 18.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            if (module.content.isNotBlank()) {
                                                Text(
                                                    text = module.content.trim(),
                                                    color = SageTextMuted,
                                                    fontSize = 12.sp,
                                                    lineHeight = 17.sp,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }

                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(
                                                    Brush.horizontalGradient(
                                                        listOf(SagePrimaryStart, SagePrimary)
                                                    )
                                                )
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "Study",
                                                color = Color.White,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomTopicsContent(
    allTopics: List<TopicEntity>,
    activeTopicId: Long,
    isCreatingCustom: Boolean,
    customTitle: String,
    customMode: String,
    onStartCreate: () -> Unit,
    onCancelCreate: () -> Unit,
    onCustomTitleChange: (String) -> Unit,
    onCustomModeChange: (String) -> Unit,
    onSubmitCreate: () -> Unit,
    onSelectExistingTopic: (TopicEntity) -> Unit,
    onDeleteTopic: (TopicEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    if (isCreatingCustom) {
        Column(
            modifier = modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "CREATE CUSTOM STUDY TRACK",
                color = SageGold,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp
            )

            OutlinedTextField(
                value = customTitle,
                onValueChange = onCustomTitleChange,
                label = { Text("Topic or Subject Name", color = SageTextSecondary) },
                placeholder = {
                    Text(
                        text = "e.g., Computer Architecture, Quantum Algorithms",
                        color = SageTextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("custom_topic_title_input"),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SagePrimary,
                    unfocusedBorderColor = SageCardBorder,
                    focusedTextColor = SageTextPrimary,
                    unfocusedTextColor = SageTextPrimary,
                    cursorColor = SagePrimaryLight,
                    focusedContainerColor = SageRaisedSurface,
                    unfocusedContainerColor = SageRaisedSurface
                ),
                singleLine = true
            )

            Text(
                text = "SELECT PEDAGOGICAL MODE",
                color = SageTextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp
            )

            ModeSelector(
                currentMode = customMode,
                onModeChanged = onCustomModeChange
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(SageRaisedSurface)
                        .border(1.dp, SageCardBorder, RoundedCornerShape(14.dp))
                        .clickable(onClick = onCancelCreate)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Cancel",
                        color = SageTextSecondary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            Brush.horizontalGradient(listOf(SagePrimaryStart, SagePrimary))
                        )
                        .clickable(enabled = customTitle.isNotBlank(), onClick = onSubmitCreate)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Start Session",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    } else {
        Column(
            modifier = modifier.padding(horizontal = 16.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.horizontalGradient(listOf(SagePrimaryStart, SagePrimary))
                    )
                    .clickable(onClick = onStartCreate)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag("create_custom_topic_button"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "New Custom Topic",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (allTopics.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No custom topics yet",
                        color = SageTextMuted,
                        fontSize = 14.sp
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(allTopics, key = { it.id }) { topic ->
                        val isSelected = topic.id == activeTopicId

                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected) com.example.ui.theme.SageUserBubble else SageRaisedSurface,
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) SagePrimary else SageCardBorder
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectExistingTopic(topic) }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = topic.title,
                                        color = SageTextPrimary,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        lineHeight = 20.sp
                                    )
                                    if (topic.mode.isNotBlank()) {
                                        Text(
                                            text = "Mode: ${topic.mode}",
                                            color = SagePrimaryLight,
                                            fontSize = 12.sp,
                                            lineHeight = 16.sp
                                        )
                                    }
                                }

                                if (allTopics.size > 1) {
                                    IconButton(
                                        onClick = { onDeleteTopic(topic) },
                                        modifier = Modifier.size(44.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = "Delete topic ${topic.title}",
                                            tint = SageError.copy(alpha = 0.85f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
