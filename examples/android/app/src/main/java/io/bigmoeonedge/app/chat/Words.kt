package io.bigmoeonedge.app.chat

import androidx.annotation.StringRes
import io.bigmoeonedge.app.R

/**
 * The words of the conversation's status line, its welcome and the figures under an answer: the
 * web UI's (ui/src/lib/text/en.ts, keys `buddy.*`, `conversation.welcome*` and `figure.*`), kept in
 * one place so the three UIs say the same thing. Where the web says "this computer" the phone says
 * "this phone"; the welcome drops the folder clause, since a phone has no workspaces.
 *
 * Every word is a string resource, so a person reads it in their own language: whoever shows one
 * resolves it ([androidx.compose.ui.res.stringResource] where it composes, [android.content.Context.getString]
 * where it does not).
 */
object Words {
    @StringRes val UNREACHABLE = R.string.chat_unreachable
    @StringRes val CONNECTING = R.string.chat_connecting
    @StringRes val MEASURING = R.string.chat_measuring
    @StringRes val LOADING = R.string.chat_loading_model
    @StringRes val LOAD_ERROR = R.string.chat_load_error
    @StringRes val WRITING_UNSEEN = R.string.chat_writing_answer
    @StringRes val THINKING = R.string.chat_thinking
    @StringRes val SENDING = R.string.chat_sending
    @StringRes val READING = R.string.chat_reading
    @StringRes val READING_LONG = R.string.chat_reading_long
    @StringRes val NO_MODEL = R.string.chat_no_model
    @StringRes val STOPPED = R.string.chat_stopped

    @StringRes val PRIVATE = R.string.chat_private
    @StringRes val WELCOME = R.string.chat_welcome
    @StringRes val WELCOME_LINE = R.string.chat_welcome_line
    /** Questions to try on an empty conversation, once a model can answer them. */
    val TRIES: List<Int> = listOf(
        R.string.chat_try_lisbon,
        R.string.chat_try_interest,
        R.string.chat_try_email,
    )
    @StringRes val COMPOSER_LOADING = R.string.chat_composer_loading

    @StringRes val SPEED = R.string.figure_speed
    @StringRes val SPEED_HINT = R.string.figure_speed_hint
    @StringRes val CACHE = R.string.figure_cache
    @StringRes val CACHE_HINT = R.string.figure_cache_hint
    @StringRes val TIME = R.string.figure_time
    @StringRes val TIME_HINT = R.string.figure_time_hint
    @StringRes val PROMPT = R.string.figure_prompt
    @StringRes val PROMPT_HINT = R.string.figure_prompt_hint
    @StringRes val CONTEXT = R.string.figure_context
    @StringRes val CONTEXT_HINT = R.string.figure_context_hint
    @StringRes val DRAFTS = R.string.figure_drafts
    @StringRes val DRAFTS_HINT = R.string.figure_drafts_hint
    @StringRes val STOPPED_HINT = R.string.figure_stopped_hint
    @StringRes val FIGURES_OPEN = R.string.figure_open
    @StringRes val TO_PLAN = R.string.figure_to_plan
    @StringRes val TO_METRICS = R.string.figure_to_metrics
}
