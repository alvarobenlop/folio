# Integridad de los datos tras la carga

Generado con `loadtest/Evidence.java`. La carga solo escribe actuaciones y consultas al asistente. El volumen inicial es el de `loadtest/data.sql`.

| Comprobación | Esperado | Encontrado | Resultado |
|---|---|---|---|
| Clientes de la carga inicial | 5000 | 5000 | Correcto |
| Expedientes de la carga inicial | 8000 | 8000 | Correcto |
| Actuaciones iniciales | 40000 | 40000 | Correcto |
| Facturas de la serie C | 4000 | 4000 | Correcto |
| Fragmentos de documentos iniciales | 20000 | 20000 | Correcto |
| Actuaciones registradas: respuestas 200 frente a filas | 8637 o algo más, por el corte de E | 8639 | Correcto |
| Consultas al asistente: respuestas 200 frente a conversaciones | 1526 o algo más, por el corte de E | 1527 | Correcto |
| Consultas al asistente frente a su registro | 1526 o algo más, por el corte de E | 1527 | Correcto |
| Actuaciones de la carga sin persona, título o fecha | 0 | 0 | Correcto |
| Tareas abiertas sin responsable en la carga inicial | 0 | 0 | Correcto |
| Referencias de expediente repetidas | 0 | 0 | Correcto |
| Números de factura repetidos | 0 | 0 | Correcto |
| NIF de cliente repetidos | 0 | 0 | Correcto |
| Datos de la carga en otro despacho | 0 | 0 | Correcto |
| Filas huérfanas en 158 claves foráneas | 0 | 0 | Correcto |
| Referencias a otro despacho en 75 relaciones | 0 | 0 | Correcto |
| Restricciones sin validar | 0 | 0 | Correcto |
| Interbloqueos desde el arranque | 0 | 0 | Correcto |
| Bloqueos en espera al terminar | 0 | 0 | Correcto |

Transacciones confirmadas desde el arranque: 260; deshechas: 29. Conexiones de la aplicación al terminar: 0.
