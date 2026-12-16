package it.tlom.challenge;

import it.tlom.journey.JourneyRepository;
import it.tlom.journey.JourneyService;
import it.tlom.player.PlayerService;
import it.tlom.shared.ApiException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.core.Response;

/**
 * Challenge Runs measure how long a Player keeps a challenge unbroken.
 *
 * <p>Only {@code started_at} and {@code high_score_seconds} are persisted; the current duration is derived from time.
 * Checkpoint rewards are paid exactly once per Run through the personal Ledger (source key includes the Run start),
 * which keeps Ledger idempotency and the Wallet projection untouched by any new mechanism.
 */
@ApplicationScoped
public class ChallengeService {
    private static final int MAX_NAME_LENGTH = 255;
    private static final int MAX_CHECKPOINT_REWARD_XP = 1_000_000;

    @Inject ChallengeRepository repository;
    @Inject JourneyRepository journeyRepository;
    @Inject PlayerService playerService;

    public List<ChallengeResponse> challenges() {
        String playerId = playerService.currentPlayer().id();
        Instant now = Instant.now();
        return repository.findByPlayerId(playerId).stream().map(run -> toResponse(run, now)).toList();
    }

    @Transactional
    public ChallengeResponse create(String name, Long checkpointSeconds, Integer checkpointRewardXp) {
        String playerId = playerService.currentPlayer().id();
        String challengeName = name == null ? "" : name.trim();
        int rewardXp = checkpointRewardXp == null ? 0 : checkpointRewardXp;
        if (challengeName.isBlank() || challengeName.length() > MAX_NAME_LENGTH) {
            throw new ApiException(Response.Status.BAD_REQUEST, "INVALID_CHALLENGE_REQUEST");
        }
        validateCheckpoint(checkpointSeconds, rewardXp);
        String now = Instant.now().toString();
        ChallengeRun run = new ChallengeRun(
            "challenge-" + UUID.randomUUID(), playerId, challengeName, now, 0L, checkpointSeconds, rewardXp, now, "1");
        repository.add(run);
        return toResponse(run, Instant.now());
    }

    @Transactional
    public ChallengeResponse configureCheckpoint(
        String challengeId, Long checkpointSeconds, Integer checkpointRewardXp) {
        String playerId = playerService.currentPlayer().id();
        ChallengeRun run = requireRun(challengeId, playerId, true);
        int rewardXp = checkpointRewardXp == null ? 0 : checkpointRewardXp;
        validateCheckpoint(checkpointSeconds, rewardXp);
        repository.configureCheckpoint(run.id(), checkpointSeconds, rewardXp);
        return toResponse(repository.findByIdForPlayer(run.id(), playerId, false), Instant.now());
    }

    @Transactional
    public BreakResponse breakRun(String challengeId) {
        String playerId = playerService.currentPlayer().id();
        ChallengeRun run = requireRun(challengeId, playerId, true);
        Instant now = Instant.now();
        long endedRunSeconds = elapsedSeconds(run.startedAt(), now);
        int checkpointAwardedXp = awardCheckpointIfDue(run, endedRunSeconds);
        boolean newHighScore = endedRunSeconds > run.highScoreSeconds();
        long highScoreSeconds = Math.max(run.highScoreSeconds(), endedRunSeconds);
        repository.restart(run.id(), now.toString(), highScoreSeconds);
        ChallengeRun restarted = repository.findByIdForPlayer(run.id(), playerId, false);
        return new BreakResponse(endedRunSeconds, newHighScore, checkpointAwardedXp, toResponse(restarted, now));
    }

    @Transactional
    public ClaimResponse claimCheckpoint(String challengeId) {
        String playerId = playerService.currentPlayer().id();
        ChallengeRun run = requireRun(challengeId, playerId, true);
        Instant now = Instant.now();
        long currentRunSeconds = elapsedSeconds(run.startedAt(), now);
        if (run.checkpointSeconds() == null) {
            throw new ApiException(Response.Status.CONFLICT, "CHALLENGE_CHECKPOINT_NOT_CONFIGURED");
        }
        if (currentRunSeconds < run.checkpointSeconds()) {
            throw new ApiException(Response.Status.CONFLICT, "CHALLENGE_CHECKPOINT_NOT_REACHED");
        }
        int awardedXp = awardCheckpointIfDue(run, currentRunSeconds);
        return new ClaimResponse(awardedXp > 0, awardedXp, toResponse(run, now));
    }

    private ChallengeRun requireRun(String challengeId, String playerId, boolean lock) {
        ChallengeRun run = repository.findByIdForPlayer(challengeId, playerId, lock);
        if (run == null)
            throw new ApiException(Response.Status.NOT_FOUND, "CHALLENGE_NOT_FOUND");
        return run;
    }

    private int awardCheckpointIfDue(ChallengeRun run, long currentRunSeconds) {
        if (run.checkpointSeconds() == null || currentRunSeconds < run.checkpointSeconds()
            || run.checkpointRewardXp() <= 0)
            return 0;
        String sourceKey = checkpointSourceKey(run);
        if (journeyRepository.hasLedgerSource(run.playerId(), sourceKey))
            return 0;
        journeyRepository.addLedger(run.playerId(),
            new JourneyRepository.LedgerState(sourceKey, JourneyService.XP_CURRENCY_ID, run.checkpointRewardXp(),
                "CHALLENGE_CHECKPOINT", run.id(), sourceKey));
        return run.checkpointRewardXp();
    }

    private static String checkpointSourceKey(ChallengeRun run) {
        return "CHALLENGE_CHECKPOINT:" + run.id() + ":" + Instant.parse(run.startedAt()).getEpochSecond();
    }

    private static void validateCheckpoint(Long checkpointSeconds, int checkpointRewardXp) {
        if (checkpointRewardXp < 0 || checkpointRewardXp > MAX_CHECKPOINT_REWARD_XP) {
            throw new ApiException(Response.Status.BAD_REQUEST, "INVALID_CHALLENGE_REQUEST");
        }
        if (checkpointSeconds == null) {
            if (checkpointRewardXp > 0)
                throw new ApiException(Response.Status.BAD_REQUEST, "INVALID_CHALLENGE_REQUEST");
            return;
        }
        if (checkpointSeconds <= 0)
            throw new ApiException(Response.Status.BAD_REQUEST, "INVALID_CHALLENGE_REQUEST");
    }

    private ChallengeResponse toResponse(ChallengeRun run, Instant now) {
        long currentRunSeconds = elapsedSeconds(run.startedAt(), now);
        boolean checkpointReached = run.checkpointSeconds() != null && currentRunSeconds >= run.checkpointSeconds();
        boolean checkpointAwarded = journeyRepository.hasLedgerSource(run.playerId(), checkpointSourceKey(run));
        return new ChallengeResponse(run.id(), run.name(), run.startedAt(), currentRunSeconds, run.highScoreSeconds(),
            currentRunSeconds > run.highScoreSeconds(), run.checkpointSeconds(), run.checkpointRewardXp(),
            checkpointReached, checkpointAwarded);
    }

    private static long elapsedSeconds(String startedAt, Instant now) {
        return Math.max(0L, Duration.between(Instant.parse(startedAt), now).getSeconds());
    }

    public record ChallengeResponse(String id, String name, String startedAt, long currentRunSeconds,
        long highScoreSeconds, boolean highScoreBeaten, Long checkpointSeconds, int checkpointRewardXp,
        boolean checkpointReached, boolean checkpointAwarded) {}

    public record BreakResponse(
        long endedRunSeconds, boolean newHighScore, int checkpointAwardedXp, ChallengeResponse challenge) {}

    public record ClaimResponse(boolean awarded, int rewardXp, ChallengeResponse challenge) {}
}
