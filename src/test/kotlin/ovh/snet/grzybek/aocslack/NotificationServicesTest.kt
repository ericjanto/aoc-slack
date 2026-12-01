package ovh.snet.grzybek.aocslack

import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`
import org.mockito.Mockito.doThrow
import org.mockito.Mockito.mock
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions

class NotificationServicesTest {
    private val client = mock(LeaderboardClient::class.java)
    private val notifier = mock(NtfyNotifier::class.java)
    private val alice = LeaderBoard.Member("Alice", 1, 2, 10, 0, 0)
    private val bob = LeaderBoard.Member("Bob", 2, 1, 20, 0, 0)
    private val inactive = LeaderBoard.Member(null, 3, 0, 0, 0, 0)
    private val leaderboard = LeaderBoard(1, "2026", mapOf("1" to alice, "2" to bob, "3" to inactive))

    @Test
    fun ranksByLocalScoreByDefaultAndFiltersInactiveMembers() {
        `when`(client.getLeaderBoard()).thenReturn(leaderboard)
        LeaderBoardService(client, notifier, true, false).notifyCurrentLeaderBoard()
        verify(notifier).sendMessage(
            "Advent of Code 2026 leaderboard",
            "1) Bob: 20 points\n2) Alice: 10 points"
        )
    }

    @Test
    fun ranksByStarsWhenEnabled() {
        `when`(client.getLeaderBoard()).thenReturn(leaderboard)
        LeaderBoardService(client, notifier, false, true).notifyCurrentLeaderBoard()
        verify(notifier).sendMessage(
            "Advent of Code 2026 leaderboard",
            "1) Alice: 2 stars\n2) Bob: 1 stars\n3) Anonymous user #3: 0 stars"
        )
    }

    @Test
    fun handlesAnEmptyRanking() {
        `when`(client.getLeaderBoard()).thenReturn(leaderboard.copy(members = emptyMap()))
        LeaderBoardService(client, notifier, true, false).notifyCurrentLeaderBoard()
        verify(notifier).sendMessage("Advent of Code 2026 leaderboard", "No members to display yet.")
    }

    @Test
    fun sendsNewStarsOnlyOnce() {
        val completed = alice.copy(completionDayLevel = mapOf(
            "1" to mapOf("1" to LeaderBoard.Member.Level(1, 1))
        ))
        val updated = leaderboard.copy(members = leaderboard.members + ("1" to completed))
        `when`(client.getLeaderBoard()).thenReturn(leaderboard, updated, updated)
        val service = ReceivedStarsService(client, notifier)
        service.notifyReceivedStarts()
        service.notifyReceivedStarts()
        verify(notifier, times(1)).sendMessage("Advent of Code - new stars", "Alice just solved part 1 of day 1 🎉")
    }

    @Test
    fun doesNotNotifyWhenThereAreNoNewStars() {
        `when`(client.getLeaderBoard()).thenReturn(leaderboard)
        ReceivedStarsService(client, notifier).notifyReceivedStarts()
        verifyNoInteractions(notifier)
    }

    @Test
    fun doesNotAdvanceTheSnapshotWhenPublishingFails() {
        val completed = alice.copy(completionDayLevel = mapOf(
            "1" to mapOf("1" to LeaderBoard.Member.Level(1, 1))
        ))
        val updated = leaderboard.copy(members = leaderboard.members + ("1" to completed))
        `when`(client.getLeaderBoard()).thenReturn(leaderboard, updated, updated)
        doThrow(IllegalStateException("ntfy unavailable"))
            .doNothing().`when`(notifier)
            .sendMessage("Advent of Code - new stars", "Alice just solved part 1 of day 1 🎉")
        val service = ReceivedStarsService(client, notifier)
        assertThatThrownBy { service.notifyReceivedStarts() }.isInstanceOf(IllegalStateException::class.java)
        service.notifyReceivedStarts()
        verify(notifier, times(2)).sendMessage("Advent of Code - new stars", "Alice just solved part 1 of day 1 🎉")
    }
}
