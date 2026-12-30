package Vista;

import java.awt.Component;
import java.awt.Container;
import java.util.List;

/**
 * Regla de layout intercambiable para {@link DetectorSolapesUi}. Cada regla
 * recibe la lista de componentes visibles recolectada en el EDT y la raiz
 * auditada, y devuelve sus hallazgos. Agregar una regla nueva no exige tocar
 * el detector: basta sumar una implementacion a su registro.
 */
@FunctionalInterface
interface LayoutRule {

    List<DetectorSolapesUi.Hallazgo> verificar(List<Component> visibles, Container raiz);
}
