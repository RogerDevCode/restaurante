package Vista;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JViewport;

/** Hijo que excede los bounds de su padre (excluye JViewport; en un viewport con
 *  layout null el limite es el preferredSize de la vista, inalcanzable por scroll). */
final class ReglaFueraDePadre implements LayoutRule {

    @Override
    public List<DetectorSolapesUi.Hallazgo> verificar(List<Component> visibles, Container raiz) {
        List<DetectorSolapesUi.Hallazgo> salida = new ArrayList<>();
        for (Component hijo : visibles) {
            revisarPadre(hijo, salida);
        }
        return salida;
    }

    private static void revisarPadre(Component hijo, List<DetectorSolapesUi.Hallazgo> salida) {
        Container padre = hijo.getParent();
        if (padre == null || padre instanceof JViewport) return;
        Rectangle b = hijo.getBounds();
        int anchoUtil = padre.getWidth();
        int altoUtil = padre.getHeight();
        if (padre.getParent() instanceof JViewport && padre.getLayout() == null) {
            Dimension pref = padre.getPreferredSize();
            if (pref.width > 0) anchoUtil = Math.min(anchoUtil, pref.width);
            if (pref.height > 0) altoUtil = Math.min(altoUtil, pref.height);
        }
        if (b.x < 0 || b.y < 0 || b.x + b.width > anchoUtil + 1
                || b.y + b.height > altoUtil + 1) {
            salida.add(new DetectorSolapesUi.Hallazgo(DetectorSolapesUi.Tipo.FUERA_DE_PADRE,
                    DetectorSolapesUi.ruta(hijo) + " excede bounds de " + DetectorSolapesUi.ruta(padre) + ": " + b,
                    hijo, padre, 0));
        }
    }
}
