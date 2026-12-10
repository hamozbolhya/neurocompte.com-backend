package com.pacioli.core.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.PropertySource;

@Configuration
@PropertySource("classpath:openapi.properties")
public class OpenApiConfig {
    public static final String BEARER_AUTH = "bearerAuth";

    @Bean
    public OpenAPI neurocompteOpenApi() {
        return new OpenAPI()
                .info(new Info().title("NeuroCompta — API backend").version("1.0.1")
                        .description("""
                                API de gestion comptable : cabinets, dossiers, exercices, pièces, écritures,
                                référentiels, utilisateurs et statistiques.

                                **Connexion** : appeler `POST /auth/login` avec `email` et `password`.
                                Le corps de la réponse est le JWT en texte brut. Dans **Authorize**, coller
                                uniquement ce token ; Swagger ajoute `Authorization: Bearer …`.
                                Les trois routes `/auth` sont publiques ; les routes métier nécessitent un JWT.
                                Les routes `/api/analytics/**` requièrent l’autorité `PACIOLI`.

                                **Formats** : dates de requête `yyyy-MM-dd` ; dates-heures d’audit
                                `yyyy-MM-dd'T'HH:mm:ss`. Les formats des champs JSON figurent dans leurs schémas.
                                Les montants JSON utilisent un point décimal. La pagination commence à `page=0` ;
                                `size`, `totalElements`, `totalPages` et `content` décrivent les pages.

                                **Validation** : `VERIFIED` / `UNVERIFIED` concerne l’écriture, indépendamment
                                du statut de traitement de sa pièce. `nextEcritureId` reste dans le même dossier,
                                tous exercices et journaux confondus. `isLast` signifie aucune autre écriture
                                non validée, même si l’écriture courante ne l’est pas encore. Les éditions
                                réinitialisent la validation. Les routes PATCH `/verify` et `/unverify` sont
                                idempotentes, sans corps, et retournent le détail actualisé. Sauvegarder ou
                                abandonner les modifications locales avant toute validation ou navigation.

                                **Erreurs** : le backend historique peut renvoyer un message texte, un objet JSON
                                ou aucun corps selon l’endpoint ; il n’existe pas d’enveloppe d’erreur uniforme.
                                Un JWT absent ou invalide peut être refusé en 403 par la chaîne de sécurité.
                                Les annotations de documentation ne modifient pas les contrôles d’accès existants.

                                Les exemples utilisent des valeurs fictives à remplacer par vos propres IDs.
                                L’URL serveur est déduite de la requête ; tout préfixe ajouté par le déploiement
                                doit également précéder les routes de documentation.
                                """))
                .components(new Components().addSecuritySchemes(BEARER_AUTH,
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")
                                .description("JWT obtenu via POST /auth/login. Coller le token sans préfixe Bearer.")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_AUTH));
    }
}
