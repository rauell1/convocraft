package com.convocraft.app.data.db

/**
 * SQL for the 1 to 2 migration, kept apart from Room so a unit test can compare it with
 * the schema Room generates (app/schemas) and catch a mismatch before it reaches a phone.
 */
object Migration1To2 {
    val STATEMENTS: List<String> = listOf(
        "ALTER TABLE `conversation_sessions` ADD COLUMN `thread_key` TEXT NOT NULL DEFAULT ''",
        "CREATE TABLE IF NOT EXISTS `chat_threads` (`thread_key` TEXT NOT NULL, `mode_id` TEXT NOT NULL, " +
            "`title` TEXT NOT NULL, `feedback_json` TEXT NOT NULL, `context_digest` TEXT NOT NULL, " +
            "`running_summary` TEXT NOT NULL, `created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL, " +
            "PRIMARY KEY(`thread_key`))",
        "CREATE INDEX IF NOT EXISTS `index_chat_threads_updated_at` ON `chat_threads` (`updated_at`)",
        "CREATE TABLE IF NOT EXISTS `chat_messages` (`thread_key` TEXT NOT NULL, " +
            "`seq` INTEGER NOT NULL, `turn_id` TEXT NOT NULL, `role` TEXT NOT NULL, `text` TEXT NOT NULL, `created_at` INTEGER NOT NULL, " +
            "`image_uris_json` TEXT NOT NULL, `attachment_labels_json` TEXT NOT NULL, `options_json` TEXT NOT NULL, " +
            "`vibe_json` TEXT NOT NULL, `model` TEXT NOT NULL, PRIMARY KEY(`thread_key`, `seq`), " +
            "FOREIGN KEY(`thread_key`) REFERENCES `chat_threads`(`thread_key`) ON UPDATE CASCADE ON DELETE CASCADE )",
        "CREATE INDEX IF NOT EXISTS `index_chat_messages_thread_key` ON `chat_messages` (`thread_key`)",
        "CREATE TABLE IF NOT EXISTS `model_runs` (`id` TEXT NOT NULL, `model` TEXT NOT NULL, `mode` TEXT NOT NULL, " +
            "`attempt` TEXT NOT NULL, `is_multimodal` INTEGER NOT NULL, `outcome` TEXT NOT NULL, " +
            "`http_code` INTEGER NOT NULL, `latency_ms` INTEGER NOT NULL, `option_count` INTEGER NOT NULL, " +
            "`output_chars` INTEGER NOT NULL, `turn_id` TEXT NOT NULL, `created_at` INTEGER NOT NULL, " +
            "PRIMARY KEY(`id`))",
        "CREATE INDEX IF NOT EXISTS `index_model_runs_created_at` ON `model_runs` (`created_at`)",
        "CREATE INDEX IF NOT EXISTS `index_model_runs_model` ON `model_runs` (`model`)",
        "CREATE TABLE IF NOT EXISTS `reply_feedback` (`id` TEXT NOT NULL, `turn_id` TEXT NOT NULL, " +
            "`option_index` INTEGER NOT NULL, `model` TEXT NOT NULL, `mode` TEXT NOT NULL, `rating` INTEGER NOT NULL, " +
            "`copied` INTEGER NOT NULL, `edited` INTEGER NOT NULL, `shared` INTEGER NOT NULL, " +
            "`created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        "CREATE INDEX IF NOT EXISTS `index_reply_feedback_model` ON `reply_feedback` (`model`)",
        "CREATE INDEX IF NOT EXISTS `index_reply_feedback_created_at` ON `reply_feedback` (`created_at`)",
    )
}
