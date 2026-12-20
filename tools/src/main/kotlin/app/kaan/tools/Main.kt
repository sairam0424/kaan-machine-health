package app.kaan.tools

import app.kaan.domain.Channel
import app.kaan.domain.CaptureFiles
import app.kaan.domain.CheckEngine
import app.kaan.domain.CheckOutcome
import app.kaan.domain.Machine
import app.kaan.domain.MachineKind
import app.kaan.dsp.AudioPipeline
import app.kaan.dsp.ChannelResult
import app.kaan.dsp.DriftThresholds
import app.kaan.dsp.InvalidRecordingException
import app.kaan.dsp.Resampler
import app.kaan.dsp.VibrationPipeline
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    exitProcess(Cli.run(args.toList(), System.out))
}

/**
 * Laptop-side analysis of the raw recordings the phone saves (imu.csv, audio.pcm, meta.json).
 * It runs the same code as the app, so a recording gives the same answer on both.
 *
 *   analyze <capture>...                       rate, strongest frequency and quality of each recording
 *   evaluate --baseline A --baseline B --baseline C <check>...
 *                                              build a baseline from three healthy recordings, score the others
 *   scatter <healthy capture>...               how much healthy repeats differ band by band (calibration)
 */
object Cli {
    const val USAGE = """usage:
  analyze <capture folder>...
  evaluate --baseline <folder> --baseline <folder> --baseline <folder> <check folder>...
  scatter <healthy capture folder>...
${NarratorCommands.USAGE}"""

    fun run(args: List<String>, out: Appendable): Int {
        if (args.isEmpty()) {
            out.appendLine(USAGE)
            return 2
        }
        return try {
            when (args[0]) {
                "analyze" -> analyze(args.drop(1), out)
                "evaluate" -> evaluate(args.drop(1), out)
                "scatter" -> scatter(args.drop(1), out)
                "narrator-scenarios" -> NarratorCommands.scenarios(args.drop(1), out)
                "narrator-check" -> NarratorCommands.check(args.drop(1), out)
                else -> {
                    out.appendLine("unknown command '${args[0]}'")
                    out.appendLine(USAGE)
                    2
                }
            }
        } catch (e: IllegalArgumentException) {
            out.appendLine("error: ${e.message}")
            1
        } catch (e: java.io.IOException) {
            out.appendLine("error: ${e.message}")
            1
        }
    }

    private fun analyze(dirs: List<String>, out: Appendable): Int {
        if (dirs.isEmpty()) {
            out.appendLine(USAGE)
            return 2
        }
        for (path in dirs) {
            val dir = File(path)
            val data = CaptureFiles.read(dir)
            val input = CaptureFiles.toRecordingInput(data)
            out.appendLine("## ${dir.name}")
            out.appendLine("label: ${data.meta.label}, device: ${data.meta.device}, sensor: ${data.meta.imuSensor}")
            val rate = Resampler.medianRateHz(input.tSeconds)
            out.appendLine(fmt("accelerometer: %d samples, delivered rate %.1f Hz (requested %d us, sensor minimum %d us)",
                data.tNs.size, rate, data.meta.imuRequestedPeriodUs, data.meta.imuSensorMinDelayUs))
            // Judged with the gate a baseline check must pass: that is what decides whether a recording can teach a normal.
            out.appendLine(channelLine("vibration", "m/s2", learningGate = true) {
                VibrationPipeline.forNativeRate(rate, VibrationPipeline.BASELINE_THRESHOLDS)
                    .process(input.tSeconds, input.x, input.y, input.z)
            })
            out.appendLine(fmt("microphone: %s at %d Hz, %d samples", data.meta.audioSource, data.meta.audioSampleRateHz, data.pcm.size))
            out.appendLine(channelLine("sound", "FS") {
                AudioPipeline.forSampleRate(input.audioRateHz).process(input.pcm)
            })
            out.appendLine()
        }
        return 0
    }

    private fun evaluate(args: List<String>, out: Appendable): Int {
        val baselines = ArrayList<String>()
        val checks = ArrayList<String>()
        var i = 0
        while (i < args.size) {
            if (args[i] == "--baseline") {
                if (i + 1 >= args.size) {
                    out.appendLine("error: --baseline needs a folder")
                    return 2
                }
                baselines.add(args[i + 1])
                i += 2
            } else {
                checks.add(args[i])
                i += 1
            }
        }
        if (baselines.size != CheckEngine.BASELINE_CHECKS) {
            out.appendLine("error: evaluate needs exactly ${CheckEngine.BASELINE_CHECKS} --baseline folders, got ${baselines.size}")
            return 2
        }

        var machine = Machine(id = "evaluation", name = "evaluation", kind = MachineKind.OTHER, createdAtEpochMs = 0)
        for (path in baselines) {
            val outcome = CheckEngine.run(machine, CaptureFiles.toRecordingInput(CaptureFiles.read(File(path))), 0)
            if (outcome is CheckOutcome.BaselineAdded) {
                machine = outcome.machine
            } else {
                out.appendLine("error: baseline recording '$path' was not accepted: ${describe(outcome)}")
                return 1
            }
        }

        out.appendLine("| capture | status | score | vibration | sound | what changed |")
        out.appendLine("|---|---|---|---|---|---|")
        for (path in checks) {
            val dir = File(path)
            // Each capture is judged on its own against the baseline: calibration needs the single-check status, not the app's repeat rule.
            val outcome = CheckEngine.run(machine, CaptureFiles.toRecordingInput(CaptureFiles.read(dir)), 0, confirm = false)
            out.appendLine(row(dir.name, outcome))
        }
        out.appendLine()
        out.appendLine("Baseline: ${baselines.joinToString(", ") { File(it).name }}. " +
            "Thresholds are the initial values (z ${DriftThresholds().watchZ}/${DriftThresholds().changedZ}, spread floor ${DriftThresholds().priorSigmaDb} dB); score 1.0 is the CHANGED line. " +
            "Each check is judged alone; the app shows CHANGED only when an earlier check was also flagged.")
        return 0
    }

    private fun scatter(dirs: List<String>, out: Appendable): Int {
        if (dirs.size < 3) {
            out.appendLine("error: scatter needs at least 3 healthy recordings, got ${dirs.size}")
            return 2
        }
        val inputs = dirs.map { CaptureFiles.toRecordingInput(CaptureFiles.read(File(it))) }
        val rate = Resampler.medianRateHz(inputs.first().tSeconds)
        val vibPipeline = VibrationPipeline.forNativeRate(rate, VibrationPipeline.BASELINE_THRESHOLDS)
        val audioPipeline = AudioPipeline.forSampleRate(inputs.first().audioRateHz)
        val vibAll = inputs.map { vibPipeline.process(it.tSeconds, it.x, it.y, it.z) }
        val sndAll = inputs.map { audioPipeline.process(it.pcm) }

        // Recordings that fail the quality gate would never be accepted into a baseline, so they must
        // not widen the spread that the scoring floor is calibrated from.
        var worst = 0.0
        for ((name, all) in listOf("vibration" to vibAll, "sound" to sndAll)) {
            val results = all.filter { it.quality.ok }
            all.withIndex().filter { !it.value.quality.ok }.forEach {
                out.appendLine("note: $name recording ${it.index + 1} excluded (${it.value.quality.issues.joinToString(", ")})")
            }
            if (results.size < 3) {
                out.appendLine("error: only ${results.size} usable $name recordings; scatter needs at least 3")
                return 1
            }
            out.appendLine("## $name: ${results.size} recordings")
            out.appendLine("| band (Hz) | mean dB | std dB |")
            out.appendLine("|---|---|---|")
            val plan = results.first().profile.plan
            for (b in 0 until plan.count) {
                val values = results.map { it.profile.bandDb[b] }
                val mean = values.average()
                val std = sqrt(values.sumOf { (it - mean) * (it - mean) } / (values.size - 1))
                worst = maxOf(worst, std)
                out.appendLine(fmt("| %.0f-%.0f | %.1f | %.2f |", plan.lowHz(b), plan.highHz(b), mean, std))
            }
            out.appendLine()
        }
        out.appendLine(fmt("largest per-band std = %.2f dB; the scoring floor (priorSigmaDb) is %.1f dB",
            worst, DriftThresholds().priorSigmaDb))
        return 0
    }

    private fun channelLine(name: String, unit: String, learningGate: Boolean = false, block: () -> ChannelResult): String = try {
        val r = block()
        val quality = if (r.quality.ok) "OK" else r.quality.issues.joinToString(", ")
        val base = fmt("%s: strongest frequency %.1f Hz, RMS %.4f %s, quality: %s (%.0f s analysed)",
            name, r.profile.peakHz, r.profile.totalRms, unit, quality, r.analysedSeconds)
        // The RMS above is the 3 to 160 Hz band total; the gate judges a slightly different number, so say which one.
        val gate = if (learningGate) fmt("; gate RMS %.4f %s, a baseline check needs at least %.3f", r.rms, unit, VibrationPipeline.BASELINE_THRESHOLDS.minRms) else ""
        // Logged, never judged: how the vibration is shared between the phone's axes, to learn from real recordings what loose contact does.
        val axes = r.axisEnergyShare.takeIf { it.size == 3 }?.let { s ->
            fmt("; axis share x %.0f%%, y %.0f%%, z %.0f%%", 100 * s[0], 100 * s[1], 100 * s[2])
        }.orEmpty()
        base + gate + axes
    } catch (e: InvalidRecordingException) {
        "$name: not analysed (${e.reason}): ${e.message}"
    } catch (e: IllegalArgumentException) {
        "$name: not analysed: ${e.message}"
    }

    private fun row(name: String, outcome: CheckOutcome): String = when (outcome) {
        is CheckOutcome.Scored -> {
            val r = outcome.record
            val top = r.notes.firstOrNull()
            val what = if (top == null) "-" else fmt("%s %d-%d Hz %+d dB%s",
                if (top.channel == Channel.VIBRATION) "vibration" else "sound",
                top.lowHz.roundToInt(), top.highHz.roundToInt(), top.deltaDb.roundToInt(),
                if (r.flatChange) " (flat)" else "")
            fmt("| %s | %s | %.2f | %.2f | %.2f | %s |", name, r.status, r.score, r.vibrationScore, r.soundScore, what)
        }
        is CheckOutcome.Rejected -> "| $name | REJECTED | - | - | - | " +
            outcome.problems.joinToString("; ") { "${it.channel?.name?.lowercase() ?: "recording"} ${it.code.name}" } + " |"
        is CheckOutcome.BaselineAdded -> "| $name | (baseline not complete) | - | - | - | - |"
    }

    private fun describe(outcome: CheckOutcome): String = when (outcome) {
        is CheckOutcome.Rejected -> outcome.problems.joinToString("; ") { "${it.code} ${it.detail}" }
        else -> outcome.javaClass.simpleName
    }

    private fun fmt(pattern: String, vararg args: Any): String = String.format(Locale.US, pattern, *args)
}
