# Componentes importados del APK fuente

Se conservaron las rutas y nombres originales dentro de `assets/fakelag_source/` para evitar colisiones con los recursos actuales de la aplicación.

- `assets/fakelag_source/assets/`: recursos que estaban en `assets/`.
- `assets/fakelag_source/res/`: recursos binarios y XML que estaban en `res/`.
- `componentes.tsv`: inventario con tipo, tamaño y SHA-256.

Estos archivos se leen como `assets`, no como recursos Android `R.drawable` o `R.raw`, porque varios nombres originales del APK están ofuscados o no cumplen las reglas de nombres de recursos Android. Para utilizarlos desde Kotlin se debe abrir, por ejemplo, `assets/fakelag_source/assets/bg.png`.

No se copiaron `classes*.dex`, `resources.arsc`, el manifiesto, bibliotecas nativas ni firmas del APK.
