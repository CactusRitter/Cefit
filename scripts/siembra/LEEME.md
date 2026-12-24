# Siembra: datos inventados en el Health Connect del EMULADOR
Una app mínima que se compila tres veces, con el nombre de paquete de Samsung Health, RENPHO y Hevy, para que Cefit vea lo mismo que en un móvil de verdad (varias fuentes, pasos repetidos, notas de Hevy).

- `bash sembrar.sh [baja|igual|sube|semana]`: compila, instala en `emulator-5554`, borra lo que sembró antes y escribe cuatro meses. **Solo funciona en el emulador**: la app se niega en un móvil real, y el guion lleva la serie fija.
- `semana`: baja, pero la última semana sube (para ver «Esta semana ha subido un poco»).
- Los datos son inventados. No usar nunca los de una persona.
