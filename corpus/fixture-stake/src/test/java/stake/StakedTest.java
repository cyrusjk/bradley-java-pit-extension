package stake;

import static org.junit.jupiter.api.Assertions.assertEquals;

import bradley.annotations.Stake;
import bradley.annotations.StakeLevel;
import org.junit.jupiter.api.Test;

class StakedTest {

    @Test
    @Stake(level = StakeLevel.CRITICAL, text = "critical branch")
    void criticalValueIsExact() {
        assertEquals(42, Staked.criticalValue());
    }

    @Test
    @Stake(level = StakeLevel.IGNORABLE)
    void ignorableLabelIsOnlyTouched() {
        Staked.ignorableLabel();
    }

    @Test
    void normalLabelIsOnlyTouched() {
        Staked.normalLabel();
    }

    @Test
    void ledgerTotalIsExact() {
        assertEquals(7, Ledger.total());
    }
}
