import korlibs.korge.tests.ViewsForTesting
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import org.andstatus.game2048.view.ViewData
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CoroutineLifecycleTest : ViewsForTesting() {
    @Test
    fun closingDuringUndoReleasesPresentationState() = myViewsTest(this) {
        generateGame(7)
        presenter.onUndoClick()
        waitFor("undo being animated") { presenter.isPresenting.value }

        close()
        withTimeout(5_000) { korgeCoroutineScope.coroutineContext[Job]!!.join() }
        assertFalse(presenter.isPresenting.value)
    }

    @Test
    fun reinitializingCancelsOldScreenTasks() = myViewsTest(this) {
        val task = korgeCoroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
            awaitCancellation()
        }
        val replacement = CompletableDeferred<ViewData>()
        reInitialize { replacement.complete(this) }

        val newView = withTimeout(5_000) { replacement.await() }
        try {
            assertTrue(closed)
            assertTrue(task.isCompleted)
            assertTrue(task.isCancelled)
            assertFalse(newView.closed)
            newView.waitForMainViewShown(false)
        } finally {
            newView.close()
        }
    }
}
