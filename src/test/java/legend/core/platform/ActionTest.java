package legend.core.platform;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ActionTest {
  @Test
  void optionalTicksAreSkippedAfterGivingUpOnCatchingUp() throws InterruptedException {
    final boolean[] skipped = new boolean[1];
    final Action[] action = new Action[1];
    action[0] = new Action(() -> skipped[0] = action[0].skipLateTick(), 20);
    action[0].setMaxLateTicks(2);

    Thread.sleep(400);
    action[0].tick();
    assertTrue(skipped[0]);

    // Back on schedule
    Thread.sleep(60);
    action[0].tick();
    assertFalse(skipped[0]);
  }
}
