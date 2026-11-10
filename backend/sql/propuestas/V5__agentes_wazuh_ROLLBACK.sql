-- Deshace la propuesta V5 (solo con respaldo previo; descarta TODOS los registros de agentes Wazuh).
DROP TABLE IF EXISTS agentes_wazuh;
DROP FUNCTION IF EXISTS fn_validar_agente_wazuh();
DROP FUNCTION IF EXISTS fn_proteger_agente_wazuh();
