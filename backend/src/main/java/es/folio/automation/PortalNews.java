package es.folio.automation;

import java.util.UUID;

/** Novedad visible para el cliente en su portal. No pasa por las reglas de automatización. */
public record PortalNews(UUID clientId, String type, String title, String link, String dedupe) {}
