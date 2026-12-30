# Informe de cumplimiento normativo: plazos, festivos y facturación

Todo lo que sigue se contrastó el 28 de diciembre de 2026 con el BOE y la Agencia Tributaria. Los preceptos y los festivos se volvieron a comprobar el 29, sin cambios. Folio propone fechas; **la comprobación corresponde siempre a un profesional**, y un plazo no se da por bueno hasta que alguien lo confirma.

## Qué grado de comprobación tiene cada cosa

| Grado | Qué incluye |
|---|---|
| Implementado y probado | Reglas de cómputo, prórrogas, agosto y Navidad, festivos, fechas sin confirmar y trazado del cálculo |
| Contrastado con el texto oficial | 32 preceptos en el BOE, 454 festivos de 2026 y 2027 y el calendario de VeriFactu |
| Pendiente de un profesional | Que cada regla se aplique al caso concreto, las fiestas locales, los plazos especiales, VeriFactu y la protección de datos |

**Contrastar el texto de una norma no es validarla jurídicamente.** Ningún procesalista ha revisado este trabajo.

## Cómo se comprueba

| Orden | Qué hace |
|---|---|
| `python tools/boe.py` | Descarga del BOE los preceptos citados y falla si alguno ha cambiado respecto a lo guardado |
| `python tools/festivos.py` | Compara los festivos guardados con las tablas oficiales, territorio a territorio |
| `run-tests.sh LegalIT,DeadlineCalculatorTest` | Vencimientos contados a mano, también con festivos autonómicos e insulares |

El texto literal de los preceptos está en la tabla `legal_provisions`, en [legal/preceptos.json](legal/preceptos.json) y en pantalla, junto a cada regla. Se obtiene de la API de legislación consolidada del BOE, sin resumir.

## Cómo calcula el motor

1. **Fecha de la notificación.** Según cómo se recibió: directa, por LexNET con acceso, por LexNET sin acceso (tres días hábiles, LEC 162.2) o por procuradores (día siguiente, LEC 151.2).
2. **Inicio.** El día siguiente (LEC 133.1).
3. **Cuenta.** Por días, uno a uno, saltando los que la regla excluye y anotando el motivo. Por meses, de fecha a fecha (LEC 133.3).
4. **Final.** Si el último día es inhábil, pasa al siguiente hábil (LEC 133.4).
5. **Gracia.** Donde procede, hasta las 15:00 del día hábil siguiente (LEC 135.5). Se muestra aparte: no se usa como vencimiento.
6. **Avisos.** Falta el calendario de algún año, no se han elegido fiestas locales, la notificación cae en inhábil o el criterio es discutido.

El resultado guarda la traza completa. Si alguien cambia la fecha a mano, queda anotado.

## Lo que no hace

- No interpreta si un procedimiento es urgente, si hubo suspensión ni si la conciliación laboral interrumpe la caducidad: lo advierte y decide la persona.
- No conoce las fiestas locales: el BOE no las publica. Cada despacho añade las suyas con su fuente.
- No aplica la sustitución del Valle de Arán (17 de junio en lugar de otra fiesta catalana): hay que revisarlo a mano.
- Hay calendarios de 2026 y 2027. Un plazo que llegue a 2028 se calcula con aviso.
- No sustituye el criterio de un procesalista. Conviene que uno revise las reglas antes de un uso real.

## Festivos

Fuentes: [BOE-A-2025-21667](https://www.boe.es/diario_boe/txt.php?id=BOE-A-2025-21667) para 2026 y [BOE-A-2026-21254](https://www.boe.es/diario_boe/txt.php?id=BOE-A-2026-21254) para 2027. La comparación automática recorrió 454 marcas de 19 territorios en los dos años, sin diferencias. Las siete fiestas insulares de Canarias se contrastaron con la nota 1 de ambas resoluciones.

## Reglas

<!-- reglas -->
### Contestación a la demanda (juicio ordinario)

| | |
|---|---|
| Código | `LEC_CONTESTACION_ORDINARIO` |
| Orden | Civil |
| Duración | 20 días hábiles |
| No cuenta | sábados, domingos y festivos, agosto, 24 de diciembre a 6 de enero |
| Día de gracia (15:00) | sí, LEC 135.5 |
| Fundamento | LEC art. 404.1; cómputo arts. 130, 133 y 135.5 |
| Redacción vigente | [LEC 404](https://www.boe.es/buscar/act.php?id=BOE-A-2000-323#a404) desde 2015-10-01; [LEC 130](https://www.boe.es/buscar/act.php?id=BOE-A-2000-323#a130) desde 2022-12-23; [LEC 133](https://www.boe.es/buscar/act.php?id=BOE-A-2000-323#a133) desde 2010-05-04; [LEC 135](https://www.boe.es/buscar/act.php?id=BOE-A-2000-323#a135) desde 2024-03-20; [LOPJ 183](https://www.boe.es/buscar/act.php?id=BOE-A-1985-12666#acientoochentaytres) desde 2022-12-23 |
| Consultada | 2026-12-28 |
| Excepciones y límites | Sin excepciones programadas |

> El Letrado de la Administración de Justicia, examinada la demanda, dictará decreto admitiendo la misma y dará traslado de ella al demandado para que la conteste en el plazo de veinte días.
> (LEC, artículo 404, texto consolidado del BOE)

### Contestación a la demanda (juicio verbal)

| | |
|---|---|
| Código | `LEC_CONTESTACION_VERBAL` |
| Orden | Civil |
| Duración | 10 días hábiles |
| No cuenta | sábados, domingos y festivos, agosto, 24 de diciembre a 6 de enero |
| Día de gracia (15:00) | sí, LEC 135.5 |
| Fundamento | LEC art. 438.1; cómputo arts. 130, 133 y 135.5 |
| Redacción vigente | [LEC 438](https://www.boe.es/buscar/act.php?id=BOE-A-2000-323#a438) desde 2025-04-03; [LEC 130](https://www.boe.es/buscar/act.php?id=BOE-A-2000-323#a130) desde 2022-12-23; [LEC 133](https://www.boe.es/buscar/act.php?id=BOE-A-2000-323#a133) desde 2010-05-04; [LEC 135](https://www.boe.es/buscar/act.php?id=BOE-A-2000-323#a135) desde 2024-03-20; [LOPJ 183](https://www.boe.es/buscar/act.php?id=BOE-A-1985-12666#acientoochentaytres) desde 2022-12-23 |
| Consultada | 2026-12-28 |
| Excepciones y límites | Sin excepciones programadas |

> Admitida la demanda, dará traslado de ella al demandado para que la conteste por escrito en el plazo de diez días conforme a lo dispuesto para el juicio ordinario.
> (LEC, artículo 438, texto consolidado del BOE)

### Recurso de reposición civil

| | |
|---|---|
| Código | `LEC_REPOSICION` |
| Orden | Civil |
| Duración | 5 días hábiles |
| No cuenta | sábados, domingos y festivos, agosto, 24 de diciembre a 6 de enero |
| Día de gracia (15:00) | sí, LEC 135.5 |
| Fundamento | LEC art. 452.1; cómputo arts. 130, 133 y 135.5 |
| Redacción vigente | [LEC 452](https://www.boe.es/buscar/act.php?id=BOE-A-2000-323#a452) desde 2010-05-04; [LEC 130](https://www.boe.es/buscar/act.php?id=BOE-A-2000-323#a130) desde 2022-12-23; [LEC 133](https://www.boe.es/buscar/act.php?id=BOE-A-2000-323#a133) desde 2010-05-04; [LEC 135](https://www.boe.es/buscar/act.php?id=BOE-A-2000-323#a135) desde 2024-03-20; [LOPJ 183](https://www.boe.es/buscar/act.php?id=BOE-A-1985-12666#acientoochentaytres) desde 2022-12-23 |
| Consultada | 2026-12-28 |
| Excepciones y límites | Sin excepciones programadas |

> El recurso de reposición deberá interponerse en el plazo de cinco días, expresándose la infracción en que la resolución hubiera incurrido a juicio del recurrente.
> (LEC, artículo 452, texto consolidado del BOE)

### Recurso de apelación civil

| | |
|---|---|
| Código | `LEC_APELACION` |
| Orden | Civil |
| Duración | 20 días hábiles |
| No cuenta | sábados, domingos y festivos, agosto, 24 de diciembre a 6 de enero |
| Día de gracia (15:00) | sí, LEC 135.5 |
| Fundamento | LEC art. 458.1; cómputo arts. 130, 133 y 135.5 |
| Redacción vigente | [LEC 458](https://www.boe.es/buscar/act.php?id=BOE-A-2000-323#a458) desde 2024-03-20; [LEC 130](https://www.boe.es/buscar/act.php?id=BOE-A-2000-323#a130) desde 2022-12-23; [LEC 133](https://www.boe.es/buscar/act.php?id=BOE-A-2000-323#a133) desde 2010-05-04; [LEC 135](https://www.boe.es/buscar/act.php?id=BOE-A-2000-323#a135) desde 2024-03-20; [LOPJ 183](https://www.boe.es/buscar/act.php?id=BOE-A-1985-12666#acientoochentaytres) desde 2022-12-23 |
| Consultada | 2026-12-28 |
| Excepciones y límites | Sin excepciones programadas |

> El recurso de apelación se interpondrá, cumpliendo en su caso con lo dispuesto en el artículo 276, ante el tribunal que sea competente para conocer del mismo, en el plazo de veinte días desde la notificación de la resolución impugnada, debiendo acompañarse copia de dicha resolución.
> (LEC, artículo 458, texto consolidado del BOE)

### Oposición o pago en proceso monitorio

| | |
|---|---|
| Código | `LEC_MONITORIO_OPOSICION` |
| Orden | Civil |
| Duración | 20 días hábiles |
| No cuenta | sábados, domingos y festivos, agosto, 24 de diciembre a 6 de enero |
| Día de gracia (15:00) | sí, LEC 135.5 |
| Fundamento | LEC art. 815.1; cómputo arts. 130, 133 y 135.5 |
| Redacción vigente | [LEC 815](https://www.boe.es/buscar/act.php?id=BOE-A-2000-323#a815) desde 2024-03-20; [LEC 130](https://www.boe.es/buscar/act.php?id=BOE-A-2000-323#a130) desde 2022-12-23; [LEC 133](https://www.boe.es/buscar/act.php?id=BOE-A-2000-323#a133) desde 2010-05-04; [LEC 135](https://www.boe.es/buscar/act.php?id=BOE-A-2000-323#a135) desde 2024-03-20; [LOPJ 183](https://www.boe.es/buscar/act.php?id=BOE-A-1985-12666#acientoochentaytres) desde 2022-12-23 |
| Consultada | 2026-12-28 |
| Excepciones y límites | Sin excepciones programadas |

> Si los documentos aportados con la petición fueran de los previstos en el apartado 2 del artículo 812 o constituyeren un principio de prueba del derecho del peticionario, confirmado por lo que se exponga en aquella, el letrado o letrada de la Administración de Justicia requerirá al deudor para que, en el plazo de veinte días, pague al peticionario, acreditándolo ante el tribunal, o comparezca ante éste y alegue de forma fundada y motivada, en escrito de oposición, las razones por las que, a su entender, no debe, en todo o en parte, la cantidad reclamada.
> (LEC, artículo 815, texto consolidado del BOE)

### Impugnación de la oposición al monitorio (cauce verbal)

| | |
|---|---|
| Código | `LEC_MONITORIO_IMPUGNACION` |
| Orden | Civil |
| Duración | 10 días hábiles |
| No cuenta | sábados, domingos y festivos, agosto, 24 de diciembre a 6 de enero |
| Día de gracia (15:00) | sí, LEC 135.5 |
| Fundamento | LEC art. 818.2 |
| Redacción vigente | [LEC 818](https://www.boe.es/buscar/act.php?id=BOE-A-2000-323#a818) desde 2025-04-03; [LEC 130](https://www.boe.es/buscar/act.php?id=BOE-A-2000-323#a130) desde 2022-12-23; [LEC 133](https://www.boe.es/buscar/act.php?id=BOE-A-2000-323#a133) desde 2010-05-04; [LEC 135](https://www.boe.es/buscar/act.php?id=BOE-A-2000-323#a135) desde 2024-03-20; [LOPJ 183](https://www.boe.es/buscar/act.php?id=BOE-A-1985-12666#acientoochentaytres) desde 2022-12-23 |
| Consultada | 2026-12-28 |
| Excepciones y límites | Sin excepciones programadas |

> Cuando la cuantía de la pretensión no excediera de la propia del juicio verbal, el letrado o la letrada de la Administración de Justicia dictará decreto dando por terminado el proceso monitorio y acordando seguir la tramitación conforme a lo previsto para este tipo de juicio, dando traslado de la oposición al actor, quien podrá impugnarla por escrito en el plazo de diez días.
> (LEC, artículo 818, texto consolidado del BOE)

### Demanda de ordinario tras oposición al monitorio

| | |
|---|---|
| Código | `LEC_MONITORIO_DEMANDA` |
| Orden | Civil |
| Duración | 1 meses de fecha a fecha |
| No cuenta | sábados, domingos y festivos |
| Día de gracia (15:00) | sí, LEC 135.5 |
| Fundamento | LEC art. 818.2; cómputo art. 133.3 y 133.4 |
| Redacción vigente | [LEC 818](https://www.boe.es/buscar/act.php?id=BOE-A-2000-323#a818) desde 2025-04-03; [LEC 133](https://www.boe.es/buscar/act.php?id=BOE-A-2000-323#a133) desde 2010-05-04; [LEC 135](https://www.boe.es/buscar/act.php?id=BOE-A-2000-323#a135) desde 2024-03-20 |
| Consultada | 2026-12-28 |
| Excepciones y límites | Plazo por meses: se cuenta de fecha a fecha y solo se prorroga si el último día es inhábil. |

> Cuando el importe de la reclamación exceda de dicha cantidad, si el peticionario no interpusiera la demanda correspondiente dentro del plazo de un mes desde el traslado del escrito de oposición, el letrado o la letrada de la Administración de Justicia dictará decreto sobreseyendo las actuaciones y condenando en costas al acreedor.
> (LEC, artículo 818, texto consolidado del BOE)

### Plazo procesal genérico en días hábiles

| | |
|---|---|
| Código | `PROCESAL_DIAS` |
| Orden | Civil |
| Duración | 10 días hábiles |
| No cuenta | sábados, domingos y festivos, agosto, 24 de diciembre a 6 de enero |
| Día de gracia (15:00) | sí, LEC 135.5 |
| Fundamento | LEC arts. 130, 133 y 135.5; LOPJ arts. 182, 183 y 185 |
| Redacción vigente | [LEC 133](https://www.boe.es/buscar/act.php?id=BOE-A-2000-323#a133) desde 2010-05-04; [LEC 130](https://www.boe.es/buscar/act.php?id=BOE-A-2000-323#a130) desde 2022-12-23; [LEC 135](https://www.boe.es/buscar/act.php?id=BOE-A-2000-323#a135) desde 2024-03-20; [LOPJ 182](https://www.boe.es/buscar/act.php?id=BOE-A-1985-12666#acientoochentaydos) desde 2022-12-23; [LOPJ 183](https://www.boe.es/buscar/act.php?id=BOE-A-1985-12666#acientoochentaytres) desde 2022-12-23; [LOPJ 185](https://www.boe.es/buscar/act.php?id=BOE-A-1985-12666#acientoochentaycinco) desde 1985-07-03 |
| Consultada | 2026-12-28 |
| Excepciones y límites | Ajuste la duración a la que señale la resolución. |

> En el cómputo de los plazos señalados por días se excluirán los inhábiles.
> (LEC, artículo 133, texto consolidado del BOE)

### Actuación urgente (agosto hábil)

| | |
|---|---|
| Código | `PROCESAL_URGENTE` |
| Orden | Civil |
| Duración | 5 días hábiles |
| No cuenta | sábados, domingos y festivos |
| Día de gracia (15:00) | sí, LEC 135.5 |
| Fundamento | LEC arts. 131.2, 131.3 y 133.2 |
| Redacción vigente | [LEC 131](https://www.boe.es/buscar/act.php?id=BOE-A-2000-323#a131) desde 2015-10-01; [LEC 133](https://www.boe.es/buscar/act.php?id=BOE-A-2000-323#a133) desde 2010-05-04; [LEC 135](https://www.boe.es/buscar/act.php?id=BOE-A-2000-323#a135) desde 2024-03-20 |
| Consultada | 2026-12-28 |
| Excepciones y límites | Solo se excluyen sábados, domingos y festivos. Compruebe que la actuación tiene legalmente carácter urgente. |

> Para las actuaciones urgentes a que se refiere el apartado anterior serán hábiles los días del mes de agosto, sin necesidad de expresa habilitación.
> (LEC, artículo 131, texto consolidado del BOE)

### Demanda por despido (caducidad)

| | |
|---|---|
| Código | `LRJS_DESPIDO` |
| Orden | Laboral |
| Duración | 20 días hábiles |
| No cuenta | sábados, domingos y festivos |
| Día de gracia (15:00) | sí, LEC 135.5 |
| Fundamento | ET art. 59.4 (redacción vigente desde 19/11/2026); LRJS arts. 43.4 y 103.1 |
| Redacción vigente | [ET 59](https://www.boe.es/buscar/act.php?id=BOE-A-2015-11430#a59) desde 2026-11-19; [LRJS 103](https://www.boe.es/buscar/act.php?id=BOE-A-2011-15936#a103) desde 2024-03-20; [LRJS 43](https://www.boe.es/buscar/act.php?id=BOE-A-2011-15936#a43) desde 2022-12-23 |
| Consultada | 2026-12-28 |
| Excepciones y límites | Agosto y del 24/12 al 6/1 son hábiles en despido (LRJS 43.4). La papeleta de conciliación afecta al cómputo: no se calcula automáticamente. Se usan los festivos de la sede del órgano. |

> El ejercicio de la acción contra el despido o resolución de contratos temporales caducará a los veinte días siguientes de aquel en que se hubiera producido.
> (ET, artículo 59, texto consolidado del BOE)

### Anuncio del recurso de suplicación

| | |
|---|---|
| Código | `LRJS_SUPLICACION_ANUNCIO` |
| Orden | Laboral |
| Duración | 5 días hábiles |
| No cuenta | sábados, domingos y festivos, agosto, 24 de diciembre a 6 de enero |
| Día de gracia (15:00) | sí, LEC 135.5 |
| Fundamento | LRJS arts. 43 y 194 |
| Redacción vigente | [LRJS 194](https://www.boe.es/buscar/act.php?id=BOE-A-2011-15936#a194) desde 2011-12-11; [LRJS 43](https://www.boe.es/buscar/act.php?id=BOE-A-2011-15936#a43) desde 2022-12-23 |
| Consultada | 2026-12-28 |
| Excepciones y límites | En las modalidades del art. 43.4 LRJS (despido, vacaciones, tutela de derechos fundamentales…) agosto y Navidad son hábiles: use entonces la regla urgente. |

> El recurso de suplicación deberá anunciarse dentro de los cinco días siguientes a la notificación de la sentencia, bastando para ello la mera manifestación de la parte o de su abogado, graduado social colegiado o de su representante, al hacerle la notificación de aquélla, de su propósito de entablarlo.
> (LRJS, artículo 194, texto consolidado del BOE)

### Interposición de recurso contencioso-administrativo

| | |
|---|---|
| Código | `LJCA_CONTENCIOSO` |
| Orden | Contencioso |
| Duración | 2 meses de fecha a fecha |
| No cuenta | sábados, domingos y festivos, agosto |
| Día de gracia (15:00) | sí, LEC 135.5 |
| Fundamento | LJCA arts. 46.1 y 128.2 |
| Redacción vigente | [LJCA 46](https://www.boe.es/buscar/act.php?id=BOE-A-1998-16718#a46) desde 1998-12-14; [LJCA 128](https://www.boe.es/buscar/act.php?id=BOE-A-1998-16718#a128) desde 2010-05-04 |
| Consultada | 2026-12-28 |
| Excepciones y límites | Acto expreso. En agosto no corre el plazo, salvo en protección de derechos fundamentales. |

> El plazo para interponer el recurso contencioso-administrativo será de dos meses contados desde el día siguiente al de la publicación de la disposición impugnada o al de la notificación o publicación del acto que ponga fin a la vía administrativa, si fuera expreso.
> (LJCA, artículo 46, texto consolidado del BOE)

### Reposición contencioso-administrativa

| | |
|---|---|
| Código | `LJCA_REPOSICION` |
| Orden | Contencioso |
| Duración | 5 días hábiles |
| No cuenta | sábados, domingos y festivos, agosto, 24 de diciembre a 6 de enero |
| Día de gracia (15:00) | sí, LEC 135.5 |
| Fundamento | LJCA arts. 79.3 y 128 |
| Redacción vigente | [LJCA 79](https://www.boe.es/buscar/act.php?id=BOE-A-1998-16718#a79) desde 2024-03-20; [LJCA 128](https://www.boe.es/buscar/act.php?id=BOE-A-1998-16718#a128) desde 2010-05-04 |
| Consultada | 2026-12-28 |
| Excepciones y límites | Sin excepciones programadas |

> El recurso de reposición se interpondrá en el plazo de cinco días a contar desde el siguiente al de la notificación de la resolución impugnada.
> (LJCA, artículo 79, texto consolidado del BOE)

### Apelación contencioso-administrativa

| | |
|---|---|
| Código | `LJCA_APELACION` |
| Orden | Contencioso |
| Duración | 15 días hábiles |
| No cuenta | sábados, domingos y festivos, agosto, 24 de diciembre a 6 de enero |
| Día de gracia (15:00) | sí, LEC 135.5 |
| Fundamento | LJCA arts. 85.1 y 128 |
| Redacción vigente | [LJCA 85](https://www.boe.es/buscar/act.php?id=BOE-A-1998-16718#a85) desde 2024-03-20; [LJCA 128](https://www.boe.es/buscar/act.php?id=BOE-A-1998-16718#a128) desde 2010-05-04 |
| Consultada | 2026-12-28 |
| Excepciones y límites | Sin excepciones programadas |

> El recurso de apelación se interpondrá ante el Juzgado que hubiere dictado la sentencia que se apele, dentro de los quince días siguientes al de su notificación, mediante escrito razonado que deberá contener las alegaciones en que se fundamente el recurso.
> (LJCA, artículo 85, texto consolidado del BOE)

### Preparación del recurso de casación contencioso

| | |
|---|---|
| Código | `LJCA_CASACION` |
| Orden | Contencioso |
| Duración | 30 días hábiles |
| No cuenta | sábados, domingos y festivos, agosto, 24 de diciembre a 6 de enero |
| Día de gracia (15:00) | sí, LEC 135.5 |
| Fundamento | LJCA arts. 89.1 y 128 |
| Redacción vigente | [LJCA 89](https://www.boe.es/buscar/act.php?id=BOE-A-1998-16718#a89) desde 2023-07-29; [LJCA 128](https://www.boe.es/buscar/act.php?id=BOE-A-1998-16718#a128) desde 2010-05-04 |
| Consultada | 2026-12-28 |
| Excepciones y límites | Sin excepciones programadas |

> El recurso de casación se preparará ante la Sala de instancia en el plazo de treinta días, contados desde el siguiente al de la notificación de la resolución que se recurre, estando legitimados para ello quienes hayan sido parte en el proceso, o debieran haberlo sido.
> (LJCA, artículo 89, texto consolidado del BOE)

### Recurso de alzada (acto expreso)

| | |
|---|---|
| Código | `LPAC_ALZADA` |
| Orden | Administrativo |
| Duración | 1 meses de fecha a fecha |
| No cuenta | sábados, domingos y festivos |
| Día de gracia (15:00) | no |
| Fundamento | Ley 39/2015 arts. 30.4, 30.5 y 122.1 |
| Redacción vigente | [LPAC 122](https://www.boe.es/buscar/act.php?id=BOE-A-2015-10565#a122) desde 2016-10-02; [LPAC 30](https://www.boe.es/buscar/act.php?id=BOE-A-2015-10565#a30) desde 2016-10-02 |
| Consultada | 2026-12-28 |
| Excepciones y límites | Vía administrativa: agosto es hábil y no existe día de gracia. |

> El plazo para la interposición del recurso de alzada será de un mes, si el acto fuera expreso.
> (LPAC, artículo 122, texto consolidado del BOE)

### Recurso potestativo de reposición (acto expreso)

| | |
|---|---|
| Código | `LPAC_REPOSICION` |
| Orden | Administrativo |
| Duración | 1 meses de fecha a fecha |
| No cuenta | sábados, domingos y festivos |
| Día de gracia (15:00) | no |
| Fundamento | Ley 39/2015 arts. 30.4, 30.5 y 124.1 |
| Redacción vigente | [LPAC 124](https://www.boe.es/buscar/act.php?id=BOE-A-2015-10565#a124) desde 2016-10-02; [LPAC 30](https://www.boe.es/buscar/act.php?id=BOE-A-2015-10565#a30) desde 2016-10-02 |
| Consultada | 2026-12-28 |
| Excepciones y límites | Vía administrativa: agosto es hábil y no existe día de gracia. |

> El plazo para la interposición del recurso de reposición será de un mes, si el acto fuera expreso.
> (LPAC, artículo 124, texto consolidado del BOE)

### Trámite administrativo en días hábiles

| | |
|---|---|
| Código | `LPAC_DIAS` |
| Orden | Administrativo |
| Duración | 10 días hábiles |
| No cuenta | sábados, domingos y festivos |
| Día de gracia (15:00) | no |
| Fundamento | Ley 39/2015 arts. 30.2, 30.3, 30.5 y 30.6 |
| Redacción vigente | [LPAC 30](https://www.boe.es/buscar/act.php?id=BOE-A-2015-10565#a30) desde 2016-10-02 |
| Consultada | 2026-12-28 |
| Excepciones y límites | Ajuste la duración a la indicada en la notificación. |

> Siempre que por Ley o en el Derecho de la Unión Europea no se exprese otro cómputo, cuando los plazos se señalen por días, se entiende que éstos son hábiles, excluyéndose del cómputo los sábados, los domingos y los declarados festivos.
> (LPAC, artículo 30, texto consolidado del BOE)

### Recurso de reforma (instrucción)

| | |
|---|---|
| Código | `LECRIM_REFORMA` |
| Orden | Penal |
| Duración | 3 días hábiles |
| No cuenta | nada: cuentan todos los días |
| Día de gracia (15:00) | no |
| Fundamento | LECrim arts. 201 y 211; LOPJ art. 184 |
| Redacción vigente | [LECRIM 211](https://www.boe.es/buscar/act.php?id=BOE-A-1882-6036#a211) desde 2010-05-04; [LECRIM 201](https://www.boe.es/buscar/act.php?id=BOE-A-1882-6036#a201) desde 2001-01-08; [LOPJ 184](https://www.boe.es/buscar/act.php?id=BOE-A-1985-12666#acientoochentaycuatro) desde 2009-11-05 |
| Consultada | 2026-12-28 |
| Excepciones y límites | Criterio prudente: en instrucción se cuentan todos los días. Si el órgano aplica LOPJ 185 (exclusión de inhábiles), el vencimiento sería posterior. |

> Los recursos de reforma o de súplica contra las resoluciones de los Jueces y Tribunales se interpondrán en el plazo de los tres días siguientes a su notificación a los que sean parte en el juicio.
> (LECRIM, artículo 211, texto consolidado del BOE)

### Recurso de apelación (instrucción)

| | |
|---|---|
| Código | `LECRIM_APELACION` |
| Orden | Penal |
| Duración | 5 días hábiles |
| No cuenta | nada: cuentan todos los días |
| Día de gracia (15:00) | no |
| Fundamento | LECrim arts. 201 y 212; LOPJ art. 184 |
| Redacción vigente | [LECRIM 212](https://www.boe.es/buscar/act.php?id=BOE-A-1882-6036#a212) desde 1997-06-01; [LECRIM 201](https://www.boe.es/buscar/act.php?id=BOE-A-1882-6036#a201) desde 2001-01-08; [LOPJ 184](https://www.boe.es/buscar/act.php?id=BOE-A-1985-12666#acientoochentaycuatro) desde 2009-11-05 |
| Consultada | 2026-12-28 |
| Excepciones y límites | Criterio prudente: en instrucción se cuentan todos los días. Si el órgano aplica LOPJ 185 (exclusión de inhábiles), el vencimiento sería posterior. |

> El recurso de apelación se entablará dentro de cinco días, a contar desde el siguiente al de la última notificación de la resolución judicial que fuere su objeto, hecha a los que expresa el art. anterior.
> (LECRIM, artículo 212, texto consolidado del BOE)
<!-- fin -->

## VeriFactu

Comprobado directamente en el BOE y en la Agencia Tributaria:

| Hecho | Fuente |
|---|---|
| El Real Decreto-ley 43/2026, de 24 de noviembre, existe, se publicó el 25 de noviembre de 2026 y entró en vigor el 26 | [BOE-A-2026-24701](https://www.boe.es/buscar/doc.php?id=BOE-A-2026-24701) |
| Está convalidado: acuerdo de la Diputación Permanente publicado el 24 de diciembre de 2026 | [BOE-A-2026-27040](https://www.boe.es/diario_boe/txt.php?id=BOE-A-2026-27040) |
| Su disposición final primera cambia el Real Decreto 1007/2023: quien usa un sistema de facturación debe tenerlo adaptado cuando acabe el plazo de la disposición final cuarta, 1.b), del Real Decreto 238/2026 | Mismo texto |
| Ese plazo es de veinticuatro meses desde la entrada en vigor de la orden de la solución pública de facturación | [BOE-A-2026-7295](https://www.boe.es/buscar/doc.php?id=BOE-A-2026-7295) |
| Esa orden es la HAC/1028/2026, publicada el 5 de octubre de 2026 y en vigor desde el 6 | [BOE-A-2026-20587](https://www.boe.es/buscar/doc.php?id=BOE-A-2026-20587) |
| Resultado: sistemas adaptados antes del **6 de octubre de 2028** | [Nota informativa de la AEAT](https://sede.agenciatributaria.gob.es/Sede/iva/sistemas-informaticos-facturacion-verifactu/nota-informativa-ampliacion-plazo-adaptacion-facturacion.html) |

**La ampliación es para quien usa el programa, no para quien lo vende.** La misma disposición mantiene para los productores y comercializadores el plazo de nueve meses desde la entrada en vigor de la orden de especificaciones (HAC/1177/2024, [BOE-A-2024-22138](https://www.boe.es/buscar/doc.php?id=BOE-A-2024-22138), en vigor desde el 29 de octubre de 2024). Ese plazo ya pasó: **para comercializar Folio como programa de facturación en España habría que adaptarlo antes, no en 2028.**

### Qué hay y qué falta

| Requisito | Estado |
|---|---|
| Factura inalterable una vez emitida | Hecho: lo impide la base de datos |
| Registro de alta con huella encadenada (algoritmo publicado por la AEAT) | Hecho y comprobado con el ejemplo oficial |
| Registro de anulación, registro de eventos y firma en modalidad no verificable | No implementado |
| Remisión a la AEAT con certificado | No implementado |
| Código QR y leyenda en la factura | No implementado |
| Declaración responsable del productor | No existe |

Folio **no está declarado conforme** con VeriFactu ni con el Real Decreto 1007/2023, y así lo dice la pantalla de integraciones.

## Protección de datos

Hay medidas técnicas (aislamiento, cifrado, permisos, registro de accesos, seudonimización), pero ninguna auditoría ni evaluación de impacto. No se declara conformidad con el RGPD, la LOPDGDD ni el ENS.
