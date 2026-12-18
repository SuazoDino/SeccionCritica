package pe.uni.seccioncritica.model;

/** Franja semanal de una clase. Los minutos se cuentan desde las 00:00 del día. */
public interface BloqueHorario {
    java.util.List<String> DIAS = java.util.List.of("", "Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo");

    TipoSesion tipo();
    int dia();
    int inicio();
    int fin();

    /** Solo los cruces práctica–práctica bloquean la matrícula; los extremos contiguos no cuentan. */
    default boolean cruzaPracticaCon(BloqueHorario otro) {
        return tipo() == TipoSesion.PRACTICA && otro.tipo() == TipoSesion.PRACTICA
                && dia() == otro.dia() && inicio() < otro.fin() && otro.inicio() < fin();
    }

    /** "Viernes · 8:00–10:00 a. m." */
    default String horario() { return formatear(dia(), inicio(), fin()); }

    /** Solo el rango de horas: "8:00–10:00 a. m." o "11:00 a. m.–1:00 p. m.". */
    default String horas() { return rango(inicio(), fin()); }

    /** Hora de inicio en formato HH:MM (24 h), para rellenar un campo de hora. */
    default String inicioTexto() { return hora(inicio()); }

    default String finTexto() { return hora(fin()); }

    static String formatear(int dia, int inicio, int fin) {
        return DIAS.get(dia) + " · " + rango(inicio, fin);
    }

    /** Rango en formato de 12 horas; si ambas horas son de la mañana o ambas de la tarde, el sufijo va una vez. */
    static String rango(int inicio, int fin) {
        boolean mismoPeriodo = (inicio < 12 * 60) == (fin < 12 * 60) && fin < 24 * 60;
        return mismoPeriodo
                ? doce(inicio, false) + "–" + doce(fin, true)
                : doce(inicio, true) + "–" + doce(fin, true);
    }

    /** 8:00 a. m., 12:30 p. m., 7:00 p. m. */
    static String doce(int minutos, boolean conSufijo) {
        int h = (minutos / 60) % 24;
        int h12 = h % 12 == 0 ? 12 : h % 12;
        return "%d:%02d".formatted(h12, minutos % 60) + (conSufijo ? (h < 12 ? " a. m." : " p. m.") : "");
    }

    private static String hora(int minutos) { return "%02d:%02d".formatted(minutos / 60, minutos % 60); }
}
