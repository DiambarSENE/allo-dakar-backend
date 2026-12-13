package sn.diafoune.allo_dakar.repositories;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Normalisation des villes utilisée par la recherche de trajets (insensible aux accents et à la casse). */
class TripSpecificationsTest {

    @Test
    void retireAccentsMajusculesEtEspaces() {
        assertEquals("thies", TripSpecifications.normalizeCity("  Thiès "));
        assertEquals("saint-louis", TripSpecifications.normalizeCity("Saint-Louis"));
        assertEquals("kaolack", TripSpecifications.normalizeCity("KAOLACK"));
    }

    @Test
    void accentsEtMajusculesDonnentLeMemeResultat() {
        assertEquals(TripSpecifications.normalizeCity("Ziguinchor"), TripSpecifications.normalizeCity("ZIGUINCHOR"));
        assertEquals(TripSpecifications.normalizeCity("Thiès"), TripSpecifications.normalizeCity("thies"));
    }
}
