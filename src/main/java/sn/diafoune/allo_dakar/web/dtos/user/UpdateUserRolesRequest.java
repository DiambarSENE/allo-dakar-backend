package sn.diafoune.allo_dakar.web.dtos.user;

import jakarta.validation.constraints.NotEmpty;
import sn.diafoune.allo_dakar.entities.enums.RoleType;

import java.util.Set;

/** Ensemble COMPLET des rôles applicatifs souhaités pour l'utilisateur (remplace les rôles actuels). */
public record UpdateUserRolesRequest(@NotEmpty Set<RoleType> roles) {
}
