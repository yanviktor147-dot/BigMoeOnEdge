package io.bigmoeonedge.app.data

import androidx.annotation.StringRes
import io.bigmoeonedge.app.R
import io.bigmoeonedge.app.chat.Text

/**
 * What each metrics-CSV column means, in one place. The engine writes the columns
 * (core/src/metrics/csv_metrics_sink.cpp); this is the reader's side of that contract, so a column
 * added there and not described here still plots — it just shows up unexplained, which is the right
 * failure. Keep the names in exact sync with the header the engine writes.
 */
enum class Better { LOWER, HIGHER, NEUTRAL }

data class MetricField(
    val name: String,
    @StringRes val short: Int,    // what it is, in a phrase
    @StringRes val measures: Int, // what the number actually counts
    val better: Better,   // and which direction is good — NEUTRAL when "it depends" is the honest answer
)

object MetricFields {
    val all: List<MetricField> = listOf(
        MetricField("turn", R.string.metric_turn_short, R.string.metric_turn_measures, Better.NEUTRAL),
        MetricField("step", R.string.metric_step_short, R.string.metric_step_measures, Better.NEUTRAL),
        MetricField("steps", R.string.metric_steps_short, R.string.metric_steps_measures, Better.NEUTRAL),

        MetricField("wall_ms", R.string.metric_wall_ms_short, R.string.metric_wall_ms_measures, Better.LOWER),
        MetricField("compute_ms", R.string.metric_compute_ms_short, R.string.metric_compute_ms_measures, Better.LOWER),
        MetricField("io_ms", R.string.metric_io_ms_short, R.string.metric_io_ms_measures, Better.LOWER),
        MetricField("stall_ms", R.string.metric_stall_ms_short, R.string.metric_stall_ms_measures, Better.LOWER),
        MetricField("flash_wait_ms", R.string.metric_flash_wait_ms_short, R.string.metric_flash_wait_ms_measures, Better.LOWER),
        MetricField("mgmt_ms", R.string.metric_mgmt_ms_short, R.string.metric_mgmt_ms_measures, Better.LOWER),

        MetricField("read_bytes", R.string.metric_read_bytes_short, R.string.metric_read_bytes_measures, Better.LOWER),
        MetricField("cache_hit_pct", R.string.metric_cache_hit_pct_short, R.string.metric_cache_hit_pct_measures, Better.HIGHER),

        MetricField("majflt", R.string.metric_majflt_short, R.string.metric_majflt_measures, Better.LOWER),
        MetricField("majflt_mib", R.string.metric_majflt_mib_short, R.string.metric_majflt_mib_measures, Better.LOWER),
        MetricField("cpu_ms", R.string.metric_cpu_ms_short, R.string.metric_cpu_ms_measures, Better.NEUTRAL),

        MetricField("cache_budget_mib", R.string.metric_cache_budget_mib_short, R.string.metric_cache_budget_mib_measures, Better.NEUTRAL),
        MetricField("dense_resident_frac", R.string.metric_dense_resident_frac_short, R.string.metric_dense_resident_frac_measures, Better.HIGHER),

        MetricField("rss_anon_mib", R.string.metric_rss_anon_mib_short, R.string.metric_rss_anon_mib_measures, Better.NEUTRAL),
        MetricField("rss_file_mib", R.string.metric_rss_file_mib_short, R.string.metric_rss_file_mib_measures, Better.NEUTRAL),
        MetricField("swap_mib", R.string.metric_swap_mib_short, R.string.metric_swap_mib_measures, Better.LOWER),
        MetricField("rss_mib", R.string.metric_rss_mib_short, R.string.metric_rss_mib_measures, Better.NEUTRAL),

        MetricField("loop_overhead_ms", R.string.metric_loop_overhead_ms_short, R.string.metric_loop_overhead_ms_measures, Better.LOWER),

        MetricField("drain_ms", R.string.metric_drain_ms_short, R.string.metric_drain_ms_measures, Better.LOWER),
        MetricField("adopt_ms", R.string.metric_adopt_ms_short, R.string.metric_adopt_ms_measures, Better.LOWER),
        MetricField("ra_issue_ms", R.string.metric_ra_issue_ms_short, R.string.metric_ra_issue_ms_measures, Better.LOWER),
        MetricField("ra_wd_ms", R.string.metric_ra_wd_ms_short, R.string.metric_ra_wd_ms_measures, Better.LOWER),

        MetricField("mem_available_mib", R.string.metric_mem_available_mib_short, R.string.metric_mem_available_mib_measures, Better.NEUTRAL),
        MetricField("mem_free_mib", R.string.metric_mem_free_mib_short, R.string.metric_mem_free_mib_measures, Better.NEUTRAL),
        MetricField("swap_free_mib", R.string.metric_swap_free_mib_short, R.string.metric_swap_free_mib_measures, Better.NEUTRAL),
    )

    private val byName = all.associateBy { it.name }
    fun of(name: String): MetricField? = byName[name]
}

/** One fact of the CSV preamble the app writes from the server's `/api/info`, with what it means. */
data class PreambleFact(
    val key: String,
    @StringRes val label: Int,
    @StringRes val what: Int,
)

/**
 * The preamble's first line: what the server said about the loaded session (`/api/info`, its
 * `model`), which no parameter holds. These are this app's own file format, so it describes them;
 * every other preamble key is a setting, and the parameter table explains those ([ConfigGlossary]).
 */
object PreambleFacts {
    const val MODEL = "model"
    const val STREAMING = "streaming"
    // What files the app recorded before it wrote its own preamble carry for the same fact.
    const val STREAMING_BEFORE = "moe_stream"

    val all: List<PreambleFact> = listOf(
        PreambleFact("engine", R.string.preamble_engine_label, R.string.preamble_engine_what),
        PreambleFact(MODEL, R.string.preamble_model_label, R.string.preamble_model_what),
        PreambleFact("arch", R.string.preamble_arch_label, R.string.preamble_arch_what),
        PreambleFact("n_ctx", R.string.preamble_n_ctx_label, R.string.preamble_n_ctx_what),
        PreambleFact("n_expert_used", R.string.preamble_n_expert_used_label, R.string.preamble_n_expert_used_what),
        PreambleFact(STREAMING, R.string.preamble_streaming_label, R.string.preamble_streaming_what),
        PreambleFact("compute_threads", R.string.preamble_compute_threads_label, R.string.preamble_compute_threads_what),
        PreambleFact("busy_threads", R.string.preamble_busy_threads_label, R.string.preamble_busy_threads_what),
    )

    private val byKey = all.associateBy { it.key }

    /** Whether this key is one of the app's own facts — asked by [ConfigGlossary.rows]. */
    fun has(key: String): Boolean = byKey.containsKey(key)

    /** The fact's name in the reader's language, or null for a key this app does not know. */
    fun label(key: String, text: Text): String? = byKey[key]?.let { text.get(it.label) }
}
