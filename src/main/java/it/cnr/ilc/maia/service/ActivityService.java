package it.cnr.ilc.maia.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.stereotype.Service;

@Service
public class ActivityService {

    public static final String STATUS_PATH = "/api/system/activity";
    private static final Duration WINDOW = Duration.ofMinutes(10);

    private final Clock clock;
    private final Instant observedSince;
    private final Map<Long, ActiveUserDetail> lastSeen = new HashMap<>();
    private Instant lastAuthenticatedActivityAt;
    private final AtomicInteger inFlightRequests = new AtomicInteger();

    public ActivityService() {
        this(Clock.systemUTC());
    }

    ActivityService(Clock clock) {
        this.clock = clock;
        observedSince = clock.instant();
    }

    public synchronized void recordAuthenticatedActivity(long userId, String username) {
        Instant now = clock.instant();
        var activity = new ActiveUserDetail(username == null || username.isBlank() ? "-" : username, now);
        lastSeen.merge(userId, activity, (previous, current) ->
                current.lastActivityAt().isBefore(previous.lastActivityAt()) ? previous : current);
        if (lastAuthenticatedActivityAt == null || now.isAfter(lastAuthenticatedActivityAt)) {
            lastAuthenticatedActivityAt = now;
        }
    }

    public void requestStarted() {
        inFlightRequests.incrementAndGet();
    }

    public void requestFinished() {
        inFlightRequests.decrementAndGet();
    }

    public synchronized ActivitySnapshot snapshot(long callerUserId) {
        Instant now = clock.instant();
        Instant cutoff = now.minus(WINDOW);
        lastSeen.values().removeIf(activity -> activity.lastActivityAt().isBefore(cutoff));
        List<ActiveUserDetail> otherActiveUserDetails = lastSeen.entrySet().stream()
                .filter(entry -> entry.getKey() != callerUserId)
                .map(Map.Entry::getValue)
                .sorted(Comparator.comparing(ActiveUserDetail::lastActivityAt).reversed()
                        .thenComparing(ActiveUserDetail::username))
                .toList();
        return new ActivitySnapshot(observedSince, now, WINDOW.toMinutes(), lastSeen.size(), otherActiveUserDetails.size(),
                inFlightRequests.get(), lastAuthenticatedActivityAt, otherActiveUserDetails);
    }

    public record ActiveUserDetail(String username, Instant lastActivityAt) {
    }

    public record ActivitySnapshot(Instant observedSince, Instant observedAt, long windowMinutes,
            int activeUsers, int otherActiveUsers, int inFlightRequests, Instant lastAuthenticatedActivityAt,
            List<ActiveUserDetail> otherActiveUserDetails) {
    }
}
