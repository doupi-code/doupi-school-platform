package com.doupi.recruit.service;

import com.doupi.common.exception.ServiceException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AppointmentRulesTest {
    @Test void projectsOnlyPublicSlotFields() {
        var rules = AppointmentRules.parse("{\"openDaysAhead\":14,\"needAudit\":true}",
                "[{\"name\":\"上午\",\"maxQuota\":1,\"internalPhone\":\"hidden\"}]");
        assertEquals(14, rules.openDaysAhead());
        assertTrue(rules.needAudit());
        assertEquals(1, rules.quota("上午"));
        assertFalse(rules.publicView().toString().contains("hidden"));
    }
    @Test void missingMalformedAndAmbiguousRulesFailClosed() {
        for (String basic : new String[]{null, "{}", "{\"openDaysAhead\":61,\"needAudit\":true}",
                "{\"openDaysAhead\":1.5,\"needAudit\":true}", "{\"openDaysAhead\":14,\"needAudit\":\"false\"}"}) {
            var e = assertThrows(ServiceException.class, () -> AppointmentRules.parse(basic,"[{\"name\":\"上午\",\"maxQuota\":1}]"));
            assertEquals(503,e.getCode());
        }
        for (String slots : new String[]{"[]", "[{\"name\":\"上午\",\"maxQuota\":0}]",
                "[{\"name\":\"上午\",\"maxQuota\":1},{\"name\":\"上午\",\"maxQuota\":2}]"}) {
            assertThrows(ServiceException.class, () -> AppointmentRules.parse("{\"openDaysAhead\":14,\"needAudit\":false}",slots));
        }
    }
}
