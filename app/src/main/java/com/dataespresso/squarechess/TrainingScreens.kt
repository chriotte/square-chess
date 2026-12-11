package com.dataespresso.squarechess

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt
import androidx.compose.ui.text.drawText

/*
 * The structured training pages: the daily goal card on the landing screen, the course, the
 * summary after a chapter, progress by theme and the repeat set. Plain lists on every display;
 * bars and stars are solid shapes with their values as text for TalkBack, and nothing animates.
 */

/** A page under Puzzles: "‹ Puzzles", a title, then scrolling content. */
@Composable private fun TrainingPage(title: String, onBack: () -> Unit, backTo: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.pageWidth().verticalScroll(rememberScrollState()).padding(horizontal=24.dp,vertical=16.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        TextButton(onClick=onBack,contentPadding=PaddingValues(0.dp)) { Text("‹ "+(backTo ?: stringResource(R.string.puzzles))) }
        Text(title,fontFamily=FontFamily.Serif,fontSize=30.sp,modifier=Modifier.semantics { heading() })
        content()
    }
}

@Composable private fun SectionTitle(text: String) {
    Text(text,fontSize=18.sp,fontWeight=FontWeight.Medium,modifier=Modifier.padding(top=8.dp).semantics { heading() })
}

/** A horizontal bar, 0..1 filled; solid on e-ink. */
@Composable private fun Meter(fraction: Float, modifier: Modifier = Modifier, height: Dp = 8.dp) {
    val palette=LocalPalette.current
    Box(modifier.height(height).clip(RoundedCornerShape(height/2))
        .then(if(palette.eink) Modifier.border(1.dp,palette.text,RoundedCornerShape(height/2)) else Modifier.background(palette.inactiveTrack))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f,1f)).background(if(palette.eink) palette.text else palette.accent))
    }
}

/** Three stars, filled up to [count], read as "2 of 3 stars". */
@Composable fun Stars(count: Int, modifier: Modifier = Modifier) {
    val palette=LocalPalette.current
    val label=stringResource(R.string.course_stars,count)
    Row(modifier.clearAndSetSemantics { contentDescription=label }) {
        (1..3).forEach { i ->
            val on=i<=count
            Text(if(on || !palette.eink) "★" else "☆",fontSize=18.sp,
                color=if(on) (if(palette.eink) palette.text else palette.accent) else palette.muted.copy(alpha=if(palette.eink) 1f else 0.45f))
        }
    }
}

/** Selectable chips in a wrapping row; one is chosen. */
@OptIn(ExperimentalLayoutApi::class)
@Composable private fun <T> Choice(options: List<Pair<T,String>>, selected: T, onPick: (T) -> Unit, spoken: (T) -> String? = { null }) {
    FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(4.dp),
        modifier=Modifier.semantics { selectableGroup() }) {
        options.forEach { (value,label) ->
            val description=spoken(value)
            FilterChip(selected=value==selected,onClick={ onPick(value) },label={ Text(label) },
                modifier=Modifier.semantics { role=Role.RadioButton; if(description!=null) contentDescription=description })
        }
    }
}

/** Today's puzzles against the daily goal, the streak, and the goal itself. */
@Composable fun GoalCard(ui: PuzzleUi, onGoal: (Int) -> Unit) {
    val palette=LocalPalette.current
    val today=ui.days[dayKey(ui.today)] ?: 0
    val goal=ui.goal
    val run=streak(ui.days,goal,ui.today)
    val met=goal>0 && today>=goal
    val headline=when {
        met -> stringResource(R.string.goal_done)
        goal>0 -> stringResource(R.string.goal_today,today,goal)
        else -> stringResource(R.string.goal_today_nogoal,today)
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).card(palette).padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text(headline,fontWeight=FontWeight.Medium,modifier=Modifier.weight(1f))
            if(run>0) Text(pluralStringResource(R.plurals.goal_streak,run,run),fontSize=13.sp,color=if(palette.eink) palette.text else palette.accent)
        }
        if(goal>0) Meter(today.toFloat()/goal,Modifier.fillMaxWidth().semantics {
            progressBarRangeInfo=ProgressBarRangeInfo(minOf(today,goal).toFloat(),0f..goal.toFloat())
            contentDescription=headline
        })
        Text(stringResource(R.string.goal_label),fontSize=12.sp,color=palette.muted)
        val spoken=PUZZLE_GOALS.associateWith { if(it==0) null else stringResource(R.string.goal_n,it) }
        Choice(PUZZLE_GOALS.map { it to if(it==0) stringResource(R.string.goal_off) else it.toString() },goal,onGoal) { spoken[it] }
    }
}

/** The course: every chapter by section, with stars, and a button for the next chapter. */
@Composable fun CourseScreen(ui: PuzzleUi, onBack: () -> Unit, onChapter: (String) -> Unit) {
    val palette=LocalPalette.current
    val statuses=remember(ui.course,ui.progress) { ui.course.associate { it.id to chapterStatus(it,ui.progress) } }
    val next=remember(ui.course,ui.progress) { nextChapter(ui.course,ui.progress) }
    val done=statuses.values.count { it.done }
    val stars=statuses.values.sumOf { it.stars }
    TrainingPage(stringResource(R.string.course_title),onBack) {
        Text(stringResource(R.string.course_intro))
        next?.let { Button(onClick={ onChapter(it.id) },modifier=Modifier.heightIn(min=48.dp)) { Text(stringResource(R.string.course_continue)) } }
        Text(stringResource(R.string.course_progress,done,ui.course.size)+" · "+stringResource(R.string.course_star_total,stars,ui.course.size*3),color=palette.muted)
        Text(stringResource(R.string.course_stars_help),fontSize=13.sp,color=palette.muted)
        COURSE_SECTIONS.forEach { section ->
            val chapters=ui.course.filter { it.section==section.id }
            if(chapters.isEmpty()) return@forEach
            SectionTitle(stringResource(sectionName(section.id)))
            chapters.forEach { chapter ->
                val status=statuses.getValue(chapter.id)
                val current=chapter==next
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).card(palette)
                    .then(if(current) Modifier.border(2.dp,if(palette.eink) palette.text else palette.accent,RoundedCornerShape(12.dp)) else Modifier)
                    .clickable(role=Role.Button) { onChapter(chapter.id) }.heightIn(min=56.dp).padding(horizontal=14.dp,vertical=10.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Text(chapter.number.toString(),fontWeight=FontWeight.Bold,color=if(status.done) palette.text else palette.muted,
                        modifier=Modifier.width(32.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(chapterName(chapter.id)),fontWeight=FontWeight.Medium)
                        Text(stringResource(R.string.course_solved,status.solved,status.total),fontSize=12.sp,color=palette.muted)
                    }
                    Stars(status.stars)
                }
            }
        }
    }
}

/** After a pass through a chapter: stars, how many are clean, and what to do next. */
@Composable fun ChapterSummary(ui: PuzzleUi, onChapter: (String) -> Unit, onBack: () -> Unit) {
    val palette=LocalPalette.current
    val done=ui.chapterDone ?: return
    val chapter=ui.course.firstOrNull { it.id==done.chapterId } ?: return
    val status=chapterStatus(chapter,ui.progress)
    val following=ui.course.getOrNull(ui.course.indexOf(chapter)+1)
    val roundClean=done.round.count { it==AttemptResult.FIRST_TRY }
    // Back goes to the course, so the link says so.
    TrainingPage(stringResource(R.string.course_title),onBack,backTo=stringResource(R.string.course_title)) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).card(palette).padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.course_chapter_n,chapter.number),color=palette.muted)
            Text(stringResource(if(status.done) R.string.course_done_title else chapterName(chapter.id)),fontFamily=FontFamily.Serif,fontSize=24.sp,
                modifier=Modifier.semantics { heading(); liveRegion=LiveRegionMode.Polite })
            if(status.done) Stars(status.stars)
            Text(stringResource(R.string.course_solved,status.solved,status.total))
            Text(stringResource(R.string.course_done_text,status.clean,status.total))
            if(done.round.isNotEmpty()) Text(stringResource(R.string.course_round_clean,roundClean,done.round.size),fontSize=13.sp,color=palette.muted)
            if(status.done && following!=null) Button(onClick={ onChapter(following.id) },modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) {
                Text(stringResource(R.string.course_next))
            }
            if(!status.done || status.stars<3) {
                val label=stringResource(if(status.done) R.string.course_retry else R.string.course_keep_going)
                if(!status.done) Button(onClick={ onChapter(chapter.id) },modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) { Text(label) }
                else OutlinedButton(onClick={ onChapter(chapter.id) },modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) { Text(label) }
            }
            OutlinedButton(onClick=onBack,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) { Text(stringResource(R.string.course_back)) }
        }
    }
}

private fun percent(x: Double): String = "${(x*100).roundToInt()}%"

/** Totals, puzzles per day, where to practise and accuracy for every theme tried. */
@Composable fun ProgressScreen(ui: PuzzleUi, onBack: () -> Unit, onTrain: (String) -> Unit, onOne: (String) -> Unit = {}) {
    val palette=LocalPalette.current
    val weakest=remember(ui.stats) { weakestThemes(ui.stats) }
    val tried=remember(ui.stats) { ui.stats.filter { it.attempted>0 }.sortedBy { it.accuracy } }
    val untried=ui.stats.filter { it.attempted==0 }
    val run=streak(ui.days,ui.goal,ui.today)
    val chaptersDone=remember(ui.course,ui.progress) { ui.course.count { chapterStatus(it,ui.progress).done } }
    val res=appResources()
    TrainingPage(stringResource(R.string.progress_title),onBack) {
        val tiles=listOf(
            ui.totals.attempted.toString() to stringResource(R.string.puzzle_progress_attempted,ui.totals.attempted).substringBefore(':').substringBefore('：').trim(),
            (if(ui.totals.attempted>0) percent(ui.totals.firstTryRate) else "—") to stringResource(R.string.progress_first),
            run.toString() to stringResource(R.string.progress_streak),
            "$chaptersDone/${ui.course.size}" to stringResource(R.string.progress_chapters))
        tiles.chunked(2).forEach { row ->
            Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                row.forEach { (value,label) ->
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).card(palette).padding(12.dp).semantics(mergeDescendants=true) {}) {
                        Text(value,fontSize=22.sp,fontWeight=FontWeight.Bold)
                        Text(label,fontSize=12.sp,color=palette.muted)
                    }
                }
            }
        }
        if(ui.showRating) RatingsSection(ui)
        RecentPuzzles(ui,onOne)
        SectionTitle(stringResource(R.string.progress_days))
        DayBars(ui)
        if(ui.goal>0) Text(stringResource(R.string.goal_today,ui.days[dayKey(ui.today)] ?: 0,ui.goal),fontSize=13.sp,color=palette.muted)

        SectionTitle(stringResource(R.string.progress_weakest))
        if(weakest.isEmpty()) Text(stringResource(R.string.progress_weakest_none,MIN_FOR_WEAKEST),color=palette.muted)
        weakest.forEach { stat -> ThemeRow(stat,onTrain,primary=true) }

        if(tried.isNotEmpty()) {
            SectionTitle(stringResource(R.string.progress_title))
            tried.forEach { stat -> ThemeRow(stat,onTrain,primary=false) }
        }
        if(untried.isNotEmpty()) Text(stringResource(R.string.progress_not_tried)+": "+
            untried.joinToString(", ") { s -> tagName(s.tag)?.let { res.getString(it) } ?: s.tag },fontSize=13.sp,color=palette.muted)
    }
}

/** Both ratings, the game record, and a line chart of the last 30 days. */
@Composable private fun RatingsSection(ui: PuzzleUi) {
    val palette=LocalPalette.current
    val game=ui.gameRating
    SectionTitle(stringResource(R.string.rating_title))
    Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        listOf(ratingText(ui.level,ui.ratedCount) to stringResource(R.string.rating_puzzle),
            (if(game.games>0) ratingText(game.rating,game.games) else "—") to stringResource(R.string.rating_game)).forEach { (value,label) ->
            Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).card(palette).padding(12.dp).semantics(mergeDescendants=true) {}) {
                Text(value,fontSize=22.sp,fontWeight=FontWeight.Bold)
                Text(label,fontSize=12.sp,color=palette.muted)
            }
        }
    }
    if(game.games>0) Text(pluralStringResource(R.plurals.rating_games_record,game.games,game.games,game.wins,game.draws,game.losses),fontSize=13.sp,color=palette.muted)
    val days=remember(ui.today) { (29 downTo 0).map { ui.today.minusDays(it.toLong()) } }
    val series=listOf(PUZZLE_SERIES to stringResource(R.string.rating_puzzle),GAME_SERIES to stringResource(R.string.rating_game)).map { (which,label) ->
        Triple(which,label,days.mapIndexedNotNull { i,day -> ui.ratingDays[dayKey(day)]?.get(which)?.let { i to it.value } })
    }
    if(series.any { it.third.isNotEmpty() }) RatingChart(series,days)
    else Text(stringResource(R.string.rating_history_none),fontSize=13.sp,color=palette.muted)
    if(ui.ratedCount<PROVISIONAL || game.games in 1 until PROVISIONAL) Text(stringResource(R.string.rating_provisional),fontSize=13.sp,color=palette.muted)
}

/**
 * Thirty days of both ratings: puzzle rating solid, game rating dashed, a point on each line's
 * latest day. Read aloud as the values of each line.
 */
@Composable private fun RatingChart(series: List<Triple<String,String,List<Pair<Int,Int>>>>, days: List<java.time.LocalDate>) {
    val palette=LocalPalette.current
    val measurer=androidx.compose.ui.text.rememberTextMeasurer()
    val shown=series.filter { it.third.isNotEmpty() }
    val values=shown.flatMap { s -> s.third.map { it.second } }
    var lo=Math.floorDiv(values.min()-50,100)*100
    var hi=-Math.floorDiv(-(values.max()+50),100)*100
    if(hi-lo<200) hi=lo+200
    val step=if((hi-lo)/100>6) 200 else 100
    val axis=androidx.compose.ui.text.TextStyle(fontSize=10.sp,color=palette.muted)
    val dateFormat=remember { DateTimeFormatter.ofPattern("d MMM",Locale.getDefault()) }
    val spoken=shown.joinToString(". ") { s -> "${s.second}: ${s.third.joinToString(", ") { it.second.toString() }}" }
    val puzzleColour=if(palette.eink) palette.text else palette.accent
    val gameColour=palette.text
    Text(stringResource(R.string.rating_history),fontSize=13.sp,color=palette.muted)
    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(180.dp).clearAndSetSemantics { contentDescription=spoken }) {
        val left=40.dp.toPx(); val right=8.dp.toPx(); val top=8.dp.toPx(); val bottom=20.dp.toPx()
        fun x(i: Int) = left+i/(days.size-1f)*(size.width-left-right)
        fun y(v: Int) = top+(1-(v-lo)/(hi-lo).toFloat())*(size.height-top-bottom)
        var v=lo
        while(v<=hi) {
            drawLine(palette.muted.copy(alpha=0.3f),androidx.compose.ui.geometry.Offset(left,y(v)),androidx.compose.ui.geometry.Offset(size.width-right,y(v)),1.dp.toPx())
            val label=measurer.measure(v.toString(),axis)
            drawText(label,topLeft=androidx.compose.ui.geometry.Offset(left-6.dp.toPx()-label.size.width,y(v)-label.size.height/2f))
            v+=step
        }
        for(i in listOf(0,(days.size-1)/2,days.size-1)) {
            val label=measurer.measure(dateFormat.format(days[i]),axis)
            val lx=when(i) { 0 -> x(i); days.size-1 -> x(i)-label.size.width; else -> x(i)-label.size.width/2f }
            drawText(label,topLeft=androidx.compose.ui.geometry.Offset(lx,size.height-label.size.height))
        }
        for(s in shown) {
            val colour=if(s.first==PUZZLE_SERIES) puzzleColour else gameColour
            val dash=if(s.first==GAME_SERIES) androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(),5.dp.toPx())) else null
            val path=androidx.compose.ui.graphics.Path()
            s.third.forEachIndexed { n,(i,value) -> if(n==0) path.moveTo(x(i),y(value)) else path.lineTo(x(i),y(value)) }
            drawPath(path,colour,style=androidx.compose.ui.graphics.drawscope.Stroke(width=2.5.dp.toPx(),pathEffect=dash))
            val (li,lv)=s.third.last()
            drawCircle(colour,4.dp.toPx(),androidx.compose.ui.geometry.Offset(x(li),y(lv)))
        }
    }
    // The legend: a solid and a dashed sample, not colour alone.
    Row(horizontalArrangement=Arrangement.spacedBy(16.dp),verticalAlignment=Alignment.CenterVertically) {
        shown.forEach { s ->
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                val colour=if(s.first==PUZZLE_SERIES) puzzleColour else gameColour
                androidx.compose.foundation.Canvas(Modifier.width(24.dp).height(10.dp)) {
                    val dash=if(s.first==GAME_SERIES) androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(),3.dp.toPx())) else null
                    drawLine(colour,androidx.compose.ui.geometry.Offset(0f,size.height/2),androidx.compose.ui.geometry.Offset(size.width,size.height/2),2.5.dp.toPx(),pathEffect=dash)
                }
                Text(s.second,fontSize=12.sp,color=palette.muted)
            }
        }
    }
}

/** One theme: its name, tries, accuracy as a bar and a number, and Train. Fits a phone's width. */
@Composable private fun ThemeRow(stat: ThemeStat, onTrain: (String) -> Unit, primary: Boolean) {
    val palette=LocalPalette.current
    val name=tagName(stat.tag)?.let { stringResource(it) } ?: stat.tag
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).card(palette).padding(start=14.dp,end=6.dp,top=8.dp,bottom=8.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f).semantics(mergeDescendants=true) {},verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Text(name,fontWeight=FontWeight.Medium)
            Text("${stringResource(R.string.progress_first)}: ${percent(stat.accuracy)} · ${stringResource(R.string.progress_tried)}: ${stat.attempted}",
                fontSize=12.sp,color=palette.muted)
            Meter(stat.accuracy.toFloat(),Modifier.fillMaxWidth(0.9f).clearAndSetSemantics {},height=6.dp)
        }
        val label=stringResource(R.string.progress_train)
        if(primary) Button(onClick={ onTrain(stat.tag) },modifier=Modifier.heightIn(min=48.dp).semantics { contentDescription="$label: $name" }) { Text(label) }
        else TextButton(onClick={ onTrain(stat.tag) },modifier=Modifier.heightIn(min=48.dp).semantics { contentDescription="$label: $name" }) { Text(label) }
    }
}

/** Fourteen days as columns, oldest first; the counts are written above the bars and read aloud. */
@Composable private fun DayBars(ui: PuzzleUi) {
    val palette=LocalPalette.current
    val days=lastDays(ui.days,ui.today,14)
    val top=maxOf(ui.goal,days.maxOf { it.second },1)
    val dateFormat=remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }
    val spoken=days.joinToString(", ") { (day,count) -> "${dateFormat.format(day)}: $count" }
    val chart=96.dp
    Row(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription=spoken },
        horizontalArrangement=Arrangement.spacedBy(3.dp),verticalAlignment=Alignment.Bottom) {
        days.forEach { (day,count) ->
            val met=ui.goal>0 && count>=ui.goal
            Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally) {
                Text(if(count>0) count.toString() else "",fontSize=10.sp,maxLines=1,color=palette.muted)
                Box(Modifier.height(chart),contentAlignment=Alignment.BottomCenter) {
                    Box(Modifier.fillMaxWidth().height(chart*(count.toFloat()/top)).clip(RoundedCornerShape(topStart=3.dp,topEnd=3.dp))
                        .background(when {
                            palette.eink -> palette.text
                            met -> palette.accent
                            else -> palette.accent.copy(alpha=0.55f)
                        }))
                }
                Text(day.dayOfWeek.getDisplayName(TextStyle.NARROW,Locale.getDefault()),fontSize=11.sp,color=palette.muted,textAlign=TextAlign.Center)
            }
        }
    }
}

/** A repeat set: make one, play its cycles, and see the time and first-try count of each. */
@Composable fun RepeatScreen(ui: PuzzleUi, onBack: () -> Unit, onMake: (Int,RepeatSource) -> Unit, onStart: () -> Unit, onNew: () -> Unit) {
    val palette=LocalPalette.current
    val set=ui.repeatSet
    TrainingPage(stringResource(R.string.repeat_title),onBack) {
        if(set==null) {
            var size by rememberSaveable { mutableIntStateOf(20) }
            var source by rememberSaveable { mutableStateOf(RepeatSource.NEAR) }
            val hasMistakes=ui.progress.values.any { it.attempts>it.firstTrySolved }
            Text(stringResource(R.string.repeat_intro))
            Text(stringResource(R.string.repeat_size),fontWeight=FontWeight.Medium)
            Choice(REPEAT_SIZES.map { it to it.toString() },size,{ size=it })
            Text(stringResource(R.string.repeat_source),fontWeight=FontWeight.Medium)
            Choice(listOf(RepeatSource.NEAR to stringResource(R.string.repeat_near),RepeatSource.MISTAKES to stringResource(R.string.repeat_mistakes)),source,{ source=it })
            val blocked=source==RepeatSource.MISTAKES && !hasMistakes
            if(blocked) Text(stringResource(R.string.repeat_none_mistakes),fontWeight=FontWeight.Medium,modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
            Button(onClick={ onMake(size,source) },enabled=!blocked,modifier=Modifier.heightIn(min=48.dp)) { Text(stringResource(R.string.repeat_start)) }
            return@TrainingPage
        }
        val round=set.round
        ui.cycleDone?.let { done ->
            val previous=set.cycles.getOrNull(set.cycles.indexOfFirst { it.index==done.index }-1)
            val faster=previous?.takeIf { done.ms<it.ms }?.let { " "+stringResource(R.string.repeat_faster,cycleTimeText(it.ms-done.ms)) }.orEmpty()
            Text(stringResource(R.string.repeat_cycle_done,done.index,cycleTimeText(done.ms))+faster,fontWeight=FontWeight.Medium,
                modifier=Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).card(palette).padding(16.dp).semantics { liveRegion=LiveRegionMode.Polite })
        }
        val made=remember(set.created) {
            DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(java.time.Instant.ofEpochMilli(set.created).atZone(ZoneId.systemDefault()))
        }
        Text(stringResource(R.string.repeat_set_of,set.ids.size,made)+" · "+
            stringResource(if(set.source==RepeatSource.MISTAKES) R.string.repeat_mistakes else R.string.repeat_near))
        Button(onClick=onStart,modifier=Modifier.heightIn(min=48.dp)) {
            Text(stringResource(if(round.results.isNotEmpty()) R.string.repeat_continue else R.string.repeat_begin,round.index))
        }
        if(round.results.isNotEmpty()) Text(stringResource(R.string.repeat_progress,round.index,round.results.size,set.ids.size),color=palette.muted)
        Text(stringResource(R.string.repeat_tip),fontSize=13.sp,color=palette.muted)
        if(set.cycles.isNotEmpty()) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).card(palette).padding(horizontal=16.dp,vertical=8.dp)) {
            @Composable fun Cells(a: String, b: String, c: String, bold: Boolean) {
                Row(Modifier.fillMaxWidth().padding(vertical=6.dp).semantics(mergeDescendants=true) {}) {
                    val weight=if(bold) FontWeight.Medium else FontWeight.Normal
                    Text(a,Modifier.weight(1f),fontWeight=weight)
                    Text(b,Modifier.weight(1f),fontWeight=weight,textAlign=TextAlign.End)
                    Text(c,Modifier.weight(1f),fontWeight=weight,textAlign=TextAlign.End)
                }
            }
            Cells(stringResource(R.string.repeat_cycle),stringResource(R.string.repeat_time),stringResource(R.string.repeat_clean),true)
            HorizontalDivider(color=palette.muted.copy(alpha=0.4f))
            set.cycles.forEach { Cells(it.index.toString(),cycleTimeText(it.ms),"${it.clean}/${it.total}",false) }
        }
        var confirm by rememberSaveable { mutableStateOf(false) }
        OutlinedButton(onClick={ confirm=true },modifier=Modifier.heightIn(min=48.dp)) { Text(stringResource(R.string.repeat_new)) }
        if(confirm) AppAlertDialog(onDismissRequest={ confirm=false },title={ Text(stringResource(R.string.repeat_new)) },
            text={ Text(stringResource(R.string.repeat_new_confirm)) },
            confirmButton={ TextButton(onClick={ confirm=false; onNew() }) { Text(stringResource(R.string.repeat_new)) } },
            dismissButton={ TextButton(onClick={ confirm=false }) { Text(stringResource(R.string.cancel)) } })
    }
}

/** Rated puzzles: how hard and how many, then start. */
@Composable fun RatedStartScreen(ui: PuzzleUi, onBack: () -> Unit, onDifficulty: (PuzzleDifficulty) -> Unit, onFive: (Boolean) -> Unit, onStart: () -> Unit) {
    val palette=LocalPalette.current
    TrainingPage(stringResource(R.string.pz_rated),onBack) {
        if(ui.showRating) Text(stringResource(R.string.pz_rated_line,ratingText(ui.level,ui.ratedCount)),fontWeight=FontWeight.Medium)
        Text(stringResource(R.string.pz_rated_intro),fontSize=13.sp,color=palette.muted)
        SectionTitle(stringResource(R.string.pz_difficulty))
        Choice(listOf(PuzzleDifficulty.EASIER to stringResource(R.string.pz_easier),PuzzleDifficulty.NORMAL to stringResource(R.string.pz_normal),
            PuzzleDifficulty.HARDER to stringResource(R.string.pz_harder)),ui.difficulty,onDifficulty)
        SectionTitle(stringResource(R.string.pz_how_many))
        Choice(listOf(false to stringResource(R.string.pz_keep_going),true to stringResource(R.string.pz_five)),ui.fiveThenStop,onFive)
        Button(onClick=onStart,enabled=ui.puzzleCount>0,modifier=Modifier.heightIn(min=48.dp)) { Text(stringResource(R.string.pz_start)) }
    }
}

/** The local day of [time] as "yesterday", "today", "tomorrow", a weekday this week or a date. */
@Composable private fun dayWord(time: Long): String {
    val zone=java.time.ZoneId.systemDefault()
    val day=java.time.Instant.ofEpochMilli(time).atZone(zone).toLocalDate()
    val diff=java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.now(zone),day)
    return when {
        diff==-1L -> stringResource(R.string.pz_yesterday)
        diff==0L -> stringResource(R.string.pz_today)
        diff==1L -> stringResource(R.string.pz_tomorrow)
        kotlin.math.abs(diff)<7 -> day.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL,java.util.Locale.getDefault())
        else -> java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM).format(day)
    }
}
@Composable private fun rowTitle(row: PuzzleRow): String =
    (row.tag?.let { tagName(it) }?.let { stringResource(it) } ?: stringResource(R.string.puzzles))+" · "+row.rating

/** Practise again: the puzzles on the list, ready first, with Practise and remove. */
@Composable fun PracticeScreen(ui: PuzzleUi, onBack: () -> Unit, onPractise: (Boolean) -> Unit, onOne: (String) -> Unit, onRemove: (String) -> Unit) {
    val palette=LocalPalette.current
    val total=ui.practiceReady.size+ui.practiceLater.size
    var all by rememberSaveable { mutableStateOf(false) }
    val removeLabel=stringResource(R.string.pz_remove)
    TrainingPage(stringResource(R.string.pz_practice_title),onBack) {
        if(total==0) { Text(stringResource(R.string.pz_practice_empty)); return@TrainingPage }
        Text(stringResource(R.string.pz_list_count,total,ui.practiceReady.size),fontWeight=FontWeight.Medium)
        if(ui.practiceReady.isNotEmpty()) Button(onClick={ onPractise(false) },modifier=Modifier.heightIn(min=48.dp)) { Text(stringResource(R.string.pz_practise)) }
        else {
            Text(stringResource(R.string.pz_nothing_ready),color=palette.muted)
            OutlinedButton(onClick={ onPractise(true) },modifier=Modifier.heightIn(min=48.dp)) { Text(stringResource(R.string.pz_practise_anyway)) }
        }
        Text(stringResource(R.string.pz_list_intro)+" "+stringResource(R.string.pz_note),fontSize=12.sp,color=palette.muted)
        @Composable fun Row(row: PuzzleRow, ready: Boolean) {
            val r=row.record
            val status=if(ready) when {
                (r.reviewStep ?: 0)>0 -> stringResource(R.string.pz_days_of,r.reviewStep!!)
                r.lastMissAt!=null -> stringResource(R.string.pz_missed,dayWord(r.lastMissAt))
                else -> stringResource(R.string.pz_saved)
            } else stringResource(R.string.pz_from,dayWord(r.nextReviewAt ?: 0L))+if((r.reviewStep ?: 0)>0) " · "+stringResource(R.string.pz_days_of,r.reviewStep!!) else ""
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).card(palette).padding(start=16.dp,end=4.dp,top=4.dp,bottom=4.dp),
                verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(rowTitle(row),fontWeight=FontWeight.Medium)
                    Text(status,fontSize=13.sp,color=palette.muted)
                }
                TextButton(onClick={ onOne(row.id) },modifier=Modifier.heightIn(min=48.dp)) { Text(stringResource(R.string.pz_practise_this)) }
                TextButton(onClick={ onRemove(row.id) },modifier=Modifier.heightIn(min=48.dp).semantics { contentDescription=removeLabel }) { Text("✕") }
            }
        }
        if(ui.practiceReady.isNotEmpty()) { SectionTitle(stringResource(R.string.pz_ready)); ui.practiceReady.forEach { Row(it,true) } }
        if(ui.practiceLater.isNotEmpty()) {
            SectionTitle(stringResource(R.string.pz_later))
            (if(all) ui.practiceLater else ui.practiceLater.take(20)).forEach { Row(it,false) }
            if(!all && ui.practiceLater.size>20) TextButton(onClick={ all=true }) { Text(stringResource(R.string.pz_more_count,ui.practiceLater.size-20)) }
        }
    }
}

/** The last puzzles tried, newest first, each with Try again (practice). */
@Composable fun RecentPuzzles(ui: PuzzleUi, onOne: (String) -> Unit) {
    val palette=LocalPalette.current
    SectionTitle(stringResource(R.string.pz_recent))
    if(ui.recentRows.isEmpty()) { Text(stringResource(R.string.pz_recent_none),color=palette.muted); return }
    ui.recentRows.forEach { row ->
        val r=row.record
        val result=stringResource(when(r.lastResult) { AttemptResult.FIRST_TRY.name -> R.string.pz_res_first; AttemptResult.WITH_HELP.name -> R.string.pz_res_help; else -> R.string.pz_res_gave })
        val change=if(ui.showRating && r.ratedChange!=null && r.attempts==1) " · "+changeText(r.ratedChange) else ""
        val listed=if(r.onList) " · "+stringResource(R.string.pz_practice_title) else ""
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).card(palette).padding(start=16.dp,end=4.dp,top=4.dp,bottom=4.dp),
            verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(rowTitle(row),fontWeight=FontWeight.Medium)
                Text("${dayWord(r.lastAttemptAt)} · $result$change$listed",fontSize=13.sp,color=palette.muted)
            }
            TextButton(onClick={ onOne(row.id) },modifier=Modifier.heightIn(min=48.dp)) { Text(stringResource(R.string.pz_try_again)) }
        }
    }
}


/** After a puzzle or set players made: solved and first-try counts, stars for a finished set, and where next. */
@Composable fun CustomSummary(ui: PuzzleUi, onAgain: (CustomRun) -> Unit, onMyPuzzles: (() -> Unit)?, onBack: () -> Unit) {
    val palette=LocalPalette.current
    val done=ui.customDone ?: return
    val run=done.run
    val status=chapterStatus(Chapter(run.code,"custom",1,run.puzzles.map { CUSTOM_PUZZLE_PREFIX+it.code }),ui.progress)
    val roundClean=done.round.count { it==AttemptResult.FIRST_TRY }
    TrainingPage(stringResource(R.string.mp_title),onBack,backTo=stringResource(R.string.puzzles)) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).card(palette).padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text(if(run.isSet) puzzleSetName(run.name,run.number) else run.puzzles.firstOrNull()?.let { myPuzzleTitle(it) } ?: "",color=palette.muted)
            Text(stringResource(when { !status.done -> R.string.mp_title; run.isSet -> R.string.mp_set_done; else -> R.string.puzzle_solved }),fontFamily=FontFamily.Serif,fontSize=24.sp,
                modifier=Modifier.semantics { heading(); liveRegion=LiveRegionMode.Polite })
            if(status.done) Stars(status.stars)
            Text(stringResource(R.string.course_solved,status.solved,status.total))
            Text(stringResource(R.string.course_done_text,status.clean,status.total))
            if(done.round.isNotEmpty()) Text(stringResource(R.string.course_round_clean,roundClean,done.round.size),fontSize=13.sp,color=palette.muted)
            run.author?.let { Text(stringResource(R.string.mp_by,it),fontSize=13.sp,color=palette.muted) }
            Text(stringResource(R.string.mp_not_rated),fontSize=13.sp,color=palette.muted)
            Button(onClick={ onAgain(run) },modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) {
                Text(stringResource(if(status.done) R.string.course_retry else R.string.course_keep_going))
            }
            onMyPuzzles?.let { OutlinedButton(onClick=it,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) { Text(stringResource(R.string.mp_title)) } }
            OutlinedButton(onClick=onBack,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) { Text(stringResource(R.string.puzzles)) }
        }
    }
}
