package it.cnr.ilc.maia.service;

import java.time.Clock;
import java.time.Instant;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ActivityServiceTest {

    @Test
    void countsDistinctUsersInTheWindowAndRetainsLastActivityAfterTheWindow() {
        Clock clock = mock(Clock.class);
        Instant boot = Instant.parse("2026-05-01T12:00:00Z");
        when(clock.instant()).thenReturn(boot);
        ActivityService activity = new ActivityService(clock);
        assertThat(activity.snapshot(1).observedSince()).isEqualTo(boot);
        assertThat(activity.snapshot(1).lastAuthenticatedActivityAt()).isNull();

        activity.recordAuthenticatedActivity(1, "first.user");
        Instant latest = boot.plusSeconds(300);
        when(clock.instant()).thenReturn(latest);
        activity.recordAuthenticatedActivity(2, "second.user");
        activity.recordAuthenticatedActivity(2, "second.user");
        assertThat(activity.snapshot(1).activeUsers()).isEqualTo(2);
        assertThat(activity.snapshot(1).otherActiveUsers()).isEqualTo(1);
        assertThat(activity.snapshot(3).otherActiveUsers()).isEqualTo(2);

        when(clock.instant()).thenReturn(boot.plusSeconds(601));
        assertThat(activity.snapshot(1).activeUsers()).isEqualTo(1);
        assertThat(activity.snapshot(1).otherActiveUsers()).isEqualTo(1);
        assertThat(activity.snapshot(2).otherActiveUsers()).isZero();
        when(clock.instant()).thenReturn(latest.plusSeconds(601));
        assertThat(activity.snapshot(1).activeUsers()).isZero();
        assertThat(activity.snapshot(1).lastAuthenticatedActivityAt()).isEqualTo(latest);
    }

    @Test
    void usesLatestActivityPerUserIdAndSortsByTimeThenUsername() {
        Clock clock = mock(Clock.class);
        Instant boot = Instant.parse("2026-05-01T12:00:00Z");
        when(clock.instant()).thenReturn(boot);
        var activity = new ActivityService(clock);
        activity.recordAuthenticatedActivity(1, "admin");
        activity.recordAuthenticatedActivity(2, "old.name");
        activity.recordAuthenticatedActivity(3, "aaa.older");

        Instant latest = boot.plusSeconds(60);
        when(clock.instant()).thenReturn(latest);
        activity.recordAuthenticatedActivity(2, "zeta");
        activity.recordAuthenticatedActivity(4, "alpha");

        var snapshot = activity.snapshot(1);
        assertThat(snapshot.activeUsers()).isEqualTo(4);
        assertThat(snapshot.otherActiveUserDetails()).hasSize(snapshot.otherActiveUsers())
                .containsExactly(new ActivityService.ActiveUserDetail("alpha", latest),
                        new ActivityService.ActiveUserDetail("zeta", latest),
                        new ActivityService.ActiveUserDetail("aaa.older", boot));

        when(clock.instant()).thenReturn(boot.plusSeconds(601));
        var expiredCaller = activity.snapshot(1);
        assertThat(expiredCaller.otherActiveUserDetails()).hasSize(expiredCaller.otherActiveUsers())
                .extracting(ActivityService.ActiveUserDetail::username).containsExactly("alpha", "zeta");
        assertThat(expiredCaller.activeUsers()).isEqualTo(expiredCaller.otherActiveUsers());
    }
}
