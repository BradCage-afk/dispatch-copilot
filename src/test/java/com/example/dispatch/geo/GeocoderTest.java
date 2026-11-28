package com.example.dispatch.geo;

import com.example.dispatch.domain.LocationResolution;
import com.example.dispatch.domain.Relation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GeocoderTest {
    final Geocoder g = new Geocoder(new Gazetteer(Gazetteer.loadBundled()));

    @Test void exactAliasInEveryScript() {
        assertEquals("silk_board", g.resolve("silk board", null).placeId());
        assertEquals("silk_board", g.resolve("सिल्क बोर्ड", null).placeId());
        assertEquals("silk_board", g.resolve("ಸಿಲ್ಕ್ ಬೋರ್ಡ್", null).placeId());
        assertTrue(g.resolve("silk board", null).confidence() > 0.85);
    }

    @Test void fuzzyMatchesTypos() {
        LocationResolution r = g.resolve("near koramangla", null);
        assertEquals("koramangala", r.placeId());
        assertTrue(r.confidence() < 0.92, "fuzzy is less certain than exact");
        assertEquals("marathahalli_bridge", g.resolve("marathalli bridge", null).placeId());
    }

    @Test void relationsBecomeAnchorPlusOffset() {
        LocationResolution at = g.resolve("at MG Road metro", null);
        LocationResolution opp = g.resolve("opposite MG Road metro", null);
        assertEquals(Relation.OPPOSITE, opp.relation());
        assertEquals(at.placeId(), opp.placeId());
        assertTrue(opp.uncertaintyM() > at.uncertaintyM(), "offset widens the uncertainty circle");
        assertEquals(Relation.NEAR, g.resolve("Majestic ke paas", null).relation());
        assertEquals(Relation.NEAR, g.resolve("ಮೆಜೆಸ್ಟಿಕ್ ಹತ್ತಿರ", null).relation());
        assertEquals(Relation.BEHIND, g.resolve("behind Forum mall", null).relation());
    }

    @Test void longerMatchWins() {
        assertEquals("p_koramangala", g.resolve("near Koramangala police station", null).placeId());
    }

    @Test void kannadaLocativeSuffixIsStripped() {
        assertEquals("koramangala", g.resolve("ಕೋರಮಂಗಲದಲ್ಲಿ", null).placeId());
    }

    @Test void unknownPlaceStillGivesAnApproximatePin() {
        LocationResolution r = g.resolve("somewhere near the big tree", "somewhere near the big tree");
        assertNull(r.placeId());
        assertTrue(r.confidence() < 0.2);
        assertTrue(r.uncertaintyM() >= 5000);
        assertNotNull(r.point());
    }

    @Test void learnedAliasFromCorrections() {
        Gazetteer gz = new Gazetteer(Gazetteer.loadBundled());
        Geocoder geo = new Geocoder(gz);
        assertNull(geo.resolve("near the big banyan tree", null).placeId());
        gz.learn("near the big banyan tree", "lalbagh");
        assertEquals("lalbagh", geo.resolve("near the big banyan tree", null).placeId());
    }

    @Test void explicitCoordinatesAreTrusted() {
        LocationResolution r = g.resolve(null, "accident at 12.9716, 77.5946 please come");
        assertEquals(0.99, r.confidence());
    }

    @Test void jaroWinklerBasics() {
        assertEquals(1.0, JaroWinkler.similarity("abc", "abc"));
        assertTrue(JaroWinkler.similarity("koramangala", "koramangla") > 0.95);
        assertTrue(JaroWinkler.similarity("hebbal", "whitefield") < 0.75);
        assertTrue(JaroWinkler.similarity("koramangala", "koramangla") > JaroWinkler.similarity("koramangala", "kammanahalli"));
    }
}
