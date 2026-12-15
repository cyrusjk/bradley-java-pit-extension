package accesspath;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** P8.6 fixture tests: assert on one mutant per type role and leave the classified survivors alive. */
class AccessPathFixtureTest {

    @Test
    void plainServiceIsExact() {
        PlainService service = new PlainService();
        service.setCount(4);
        assertEquals(5, service.value());
        service.untested();
    }

    @Test
    void frameworkRolesAndSurvivors() {
        InjectedBean bean = new InjectedBean();
        bean.setLabel("x");
        assertEquals(2, bean.size());
        ServerConfig config = new ServerConfig();
        config.setTimeout(10);
        assertEquals(30, config.defaultTimeout());
        OrderRecord record = new OrderRecord();
        record.setQuantity(3);
        assertEquals(9, record.total());
        GeneratedHolder holder = new GeneratedHolder();
        holder.setId(1);
        holder.stamp();
        WiringSupport wiring = new WiringSupport();
        wiring.setRetries(2);
        wiring.timeout();
        Opaque opaque = new Opaque();
        opaque.setHidden(5);
    }
}
