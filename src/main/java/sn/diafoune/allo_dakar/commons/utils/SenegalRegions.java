package sn.diafoune.allo_dakar.commons.utils;

import java.util.List;

/** Les 14 régions administratives du Sénégal (valeurs acceptées pour le profil utilisateur). */
public final class SenegalRegions {

    public static final List<String> ALL = List.of(
            "Dakar", "Diourbel", "Fatick", "Kaffrine", "Kaolack", "Kédougou", "Kolda",
            "Louga", "Matam", "Saint-Louis", "Sédhiou", "Tambacounda", "Thiès", "Ziguinchor");

    private SenegalRegions() {
    }
}
