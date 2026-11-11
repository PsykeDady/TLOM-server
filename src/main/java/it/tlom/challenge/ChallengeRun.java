package it.tlom.challenge;

/**
 * A Challenge Run tracks how long a Player keeps one challenge unbroken.
 * {@code startedAt} is the only persisted time state: current duration is always derived from it.
 * {@code highScoreSeconds} is the longest completed Run. Breaking a Run updates it and restarts {@code startedAt}.
 */
public record ChallengeRun(String id, String playerId, String name, String startedAt, long highScoreSeconds,
                           Long checkpointSeconds, int checkpointRewardXp, String createdAt, String revision) { }
