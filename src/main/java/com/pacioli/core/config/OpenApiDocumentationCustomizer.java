package com.pacioli.core.config;

import com.pacioli.core.controllers.AuthController;
import com.pacioli.core.controllers.EcritureController;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.*;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.responses.ApiResponse;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.multipart.MultipartFile;

import java.util.Arrays;

import java.util.List;
import java.util.Map;

@Configuration
public class OpenApiDocumentationCustomizer {
    private static final Map<String, String> PARAMETERS = Map.ofEntries(
            Map.entry("id", "Identifiant de la ressource dans le chemin."),
            Map.entry("cabinetId", "Identifiant numérique du cabinet comptable."),
            Map.entry("dossierId", "Identifiant numérique du dossier comptable."),
            Map.entry("dossier_id", "Identifiant numérique du dossier comptable."),
            Map.entry("pieceId", "Identifiant numérique de la pièce justificative."),
            Map.entry("piece_id", "Identifiant numérique de la pièce justificative."),
            Map.entry("ecritureId", "Identifiant numérique de l’écriture comptable."),
            Map.entry("exerciseId", "Identifiant de l’exercice ; limite les écritures à sa période."),
            Map.entry("journalId", "Identifiant numérique du journal."),
            Map.entry("userId", "UUID de l’utilisateur."),
            Map.entry("roleId", "Identifiant du rôle."),
            Map.entry("userEmail", "Adresse email de l’utilisateur ; encoder les caractères réservés dans l’URL."),
            Map.entry("page", "Numéro de page à partir de 0. Voir la valeur par défaut propre à cette opération."),
            Map.entry("size", "Nombre d’éléments par page. Voir la valeur par défaut propre à cette opération."),
            Map.entry("startDate", "Borne de début de période ; utiliser le format date ou date-time indiqué."),
            Map.entry("endDate", "Borne de fin de période ; utiliser le format date ou date-time indiqué."),
            Map.entry("date", "Date recherchée, au format yyyy-MM-dd."),
            Map.entry("status", "Statut de validation : VERIFIED ou UNVERIFIED. Omettre pour inclure les deux."),
            Map.entry("journal", "Recherche partielle sur le nom/code du journal, insensible à la casse."),
            Map.entry("account", "Recherche partielle sur le numéro de compte, insensible à la casse."),
            Map.entry("label", "Recherche partielle sur le libellé d’une ligne, insensible à la casse."),
            Map.entry("debit", "Montant exact du débit d’une ligne. Zéro est accepté ; point décimal, sans séparateur de milliers."),
            Map.entry("credit", "Montant exact du crédit d’une ligne. Zéro est accepté ; point décimal, sans séparateur de milliers."),
            Map.entry("refresh", "true invalide le cache concerné et recalcule les statistiques."),
            Map.entry("activeOnly", "true limite aux éléments actifs ; false inclut les éléments inactifs."),
            Map.entry("isHold", "true suspend le compte ; false lève la suspension."),
            Map.entry("isDelete", "true marque le compte comme supprimé ; false rétablit son état logique."),
            Map.entry("code", "Code du pays ou de la devise, selon cette ressource."),
            Map.entry("currencyCode", "Code de devise, par exemple MAD ou EUR."),
            Map.entry("country", "Code du pays utilisé pour traiter la pièce, par exemple MA."),
            Map.entry("file", "Fichier binaire à envoyer dans une requête multipart/form-data."),
            Map.entry("fileType", "Type de fichier historique : balance ou fec."),
            Map.entry("userCabinetId", "Cabinet de l’auteur de l’action d’audit."),
            Map.entry("targetCabinetId", "Cabinet cible de l’action d’audit."),
            Map.entry("entityType", "Type de l’entité auditée, par exemple Ecriture ou Piece."),
            Map.entry("entityId", "Identifiant de l’entité auditée, sous forme de chaîne."),
            Map.entry("action", "Action d’audit, par exemple CREATE, UPDATE, DELETE, VERIFY ou UNVERIFY."),
            Map.entry("key", "Clé exacte du paramètre de configuration.")
    );

    @Bean
    public OperationCustomizer documentCommonParametersAndErrors() {
        return (operation, handler) -> {
            boolean publicAuth = handler.getBeanType() == AuthController.class;
            if (publicAuth) operation.setSecurity(List.of());
            if (operation.getParameters() != null) {
                operation.getParameters().forEach(parameter -> describeParameter(parameter, handler));
            }
            // Legacy upload mappings omit consumes; their documented body must still be multipart.
            if (Arrays.stream(handler.getMethodParameters())
                    .anyMatch(parameter -> MultipartFile.class.isAssignableFrom(parameter.getParameterType()))
                    && operation.getRequestBody() != null && operation.getRequestBody().getContent() != null) {
                Content content = operation.getRequestBody().getContent();
                if (!content.containsKey("multipart/form-data") && content.size() == 1) {
                    operation.getRequestBody().setContent(new Content()
                            .addMediaType("multipart/form-data", content.values().iterator().next()));
                }
            }
            // Preserve typed success responses; error payloads vary in the existing controllers/advice.
            operation.getResponses().forEach((code, response) -> {
                if (code.startsWith("4") || code.startsWith("5")) response.setContent(errorContent());
            });
            if (!publicAuth) operation.getResponses().putIfAbsent("403", new ApiResponse()
                    .description("JWT absent/invalide ou accès refusé. Le corps peut être vide.")
                    .content(errorContent()));
            operation.getResponses().putIfAbsent("500", new ApiResponse()
                    .description("Erreur interne. Message texte, objet JSON ou corps vide selon le gestionnaire.")
                    .content(errorContent()));
            return operation;
        };
    }

    private void describeParameter(Parameter parameter, HandlerMethod handler) {
        if (parameter.getDescription() == null && PARAMETERS.containsKey(parameter.getName())) {
            parameter.setDescription(PARAMETERS.get(parameter.getName()));
        }
        if (handler.getBeanType() == EcritureController.class && handler.getMethod().getName().equals("updateCompte")
                && "account".equals(parameter.getName())) {
            parameter.setDescription("ID numérique du compte cible sous forme de chaîne ; pas son numéro comptable.");
            parameter.setExample("42");
        }
        if (parameter.getExample() == null && parameter.getSchema() != null) {
            Schema<?> schema = parameter.getSchema();
            if ("date".equals(schema.getFormat())) parameter.setExample("2026-01-01");
            else if ("date-time".equals(schema.getFormat())) parameter.setExample("2026-01-01T00:00:00");
            else if ("uuid".equals(schema.getFormat())) parameter.setExample("00000000-0000-4000-8000-000000000001");
        }
    }

    private Content errorContent() {
        return new Content()
                .addMediaType("text/plain", new MediaType().schema(new StringSchema()))
                .addMediaType("application/json", new MediaType().schema(new ComposedSchema()
                        .oneOf(List.of(new StringSchema(), new ObjectSchema().additionalProperties(true)))));
    }

    @Bean
    public OpenApiCustomizer documentHistoricalUploadPath() {
        return api -> {
            // Spring's wildcard is not a usable OpenAPI path parameter. Document a concrete supported suffix.
            var path = api.getPaths().remove("/api/histoire/**");
            if (path != null) {
                Operation upload = path.getPut();
                upload.addParametersItem(new Parameter().name("dossierId").in("path").required(true)
                        .description("Identifiant du dossier, premier segment du suffixe historique.")
                        .schema(new IntegerSchema().format("int64")).example(142));
                upload.addParametersItem(new Parameter().name("filename").in("path").required(true)
                        .description("Nom du fichier historique, encodé comme un segment d’URL.")
                        .schema(new StringSchema()).example("historique.csv"));
                api.getPaths().addPathItem("/api/histoire/{dossierId}/{filename}", path);
            }
        };
    }
}
