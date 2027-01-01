---
name: swing-ui
description: "Reglas obligatorias para Swing sin solapamientos. Usar siempre al crear o arreglar UI."
---
- NUNCA uses null layout, setBounds, AbsoluteLayout, Free Design.
- SIEMPRE usa MigLayout("fillx, insets 16, gap 8") o BorderLayout + paneles anidados.
- SIEMPRE inicia con FlatLaf: `FlatIntelliJLaf.setup()` antes de crear cualquier componente.
- SIEMPRE usa `frame.pack()` + `setLocationRelativeTo(null)`, NUNCA `setSize()`.
- Para fuentes dinámicas: NUNCA `new Font("Arial",0,12)`. SIEMPRE `UIManager.getFont("Label.font").deriveFont(...)` y `FlatLaf.updateUI()`.
- Envuelve formularios largos en JScrollPane.
- Prueba mental a 100%, 125% y 150% de escala.
