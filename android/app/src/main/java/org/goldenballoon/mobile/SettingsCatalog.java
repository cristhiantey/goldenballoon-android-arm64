package org.goldenballoon.mobile;
import java.util.*;
final class SettingsCatalog {
    static final class Entry {
        final String name, title, help, section; final String[] choices;
        Entry(String name,String title,String help,String section,String options) {
            this.name=name;this.title=title;this.help=help;this.section=section;
            choices=options.isEmpty()?null:options.split(";");
        }
    }
    static final List<Entry> ALL=new ArrayList<>();
    static void add(String key,String title,String help,String section,String options) { ALL.add(new Entry(key,title,help,section,options)); }
    static {
        add("Video.FrameLimit","Límite de FPS","Limita la presentación, no acelera el juego. Más FPS necesitan potencia y una pantalla adecuada.","FPS e interpolación","original|Original;30|30 FPS;40|40 FPS;60|60 FPS;90|90 FPS;120|120 FPS;144|144 FPS;165|165 FPS;240|240 FPS;display|Frecuencia de pantalla;display-margin|Pantalla con margen;uncapped|Sin límite (más consumo)");
        add("Video.MotionSmoothing","Interpolación","Genera imágenes intermedias. Úsala con un límite superior al original. Si aparecen fallos gráficos, desactívala; no hay detección universal de GPU Mali.","FPS e interpolación","off|Desactivada;interpolate|Interpolada");
        add("Video.Aspect","Formato de pantalla","Con el ajuste automático desactivado, elige el formato de imagen. 4:3 conserva el encuadre clásico con bandas; nunca se estira.","Imagen","auto|Automático / pantalla ancha;4:3|Clásico 4:3;16:9|Panorámico 16:9;21:9|Ultrapanorámico 21:9");
        add("Video.WidescreenHUD","HUD en los bordes","Desplaza la información persistente hacia los bordes en pantalla ancha.","Imagen","");
        add("Video.RenderScale","Resolución de renderizado","Elige el detalle interno: 400p reduce carga y memoria; 720p equilibra fluidez; 1080p aporta nitidez; 2K y 4K consumen mucha más GPU y RAM. Son equivalencias aproximadas respecto a la escala base, no garantizan una salida física exacta: dependen de la pantalla, el backend y la resolución nativa.","Resolución y renderizado","0.5|400p · Super Lite;0.75|540p · Ligero;1|720p · Equilibrado;1.5|1080p · Alta definición;2|2K · Alto consumo;4|4K · Máximo / experimental");
        add("Video.GameplayFOV","Campo de visión","Original conserva la lente de cada pista. Los valores numéricos escalan la cámara respecto a la referencia de 60 grados.","Imagen","authored|Original de cada pista;40|40°;50|50°;60|60°;75|75°;90|90°;110|110°;140|140°");
        add("Video.Mode","Estilo visual","Original: referencia clásica. Restaurado: arte original a mayor fidelidad. Remasterizado: efectos experimentales. Requiere reiniciar.","Gráficos avanzados","pure|Original;restored|Restaurado;remastered|Remasterizado;custom|Personalizado");
        add("Video.RemasterFX","Efectos remasterizados","Activa los efectos de iluminación y acabado. Requiere reinicio y mayor capacidad gráfica.","Gráficos avanzados","");
        add("Video.MSAA","Suavizado de bordes","Reduce dientes de sierra. 0 es el ajuste más ligero; requiere reiniciar.","Gráficos avanzados","0|Desactivado;2|2×;4|4×;8|8×");
        add("Video.HighResolutionText","Texto de alta resolución","Mejora las fuentes compatibles. No actúa en el modo Original; requiere reiniciar.","Gráficos avanzados","");
        add("Video.WorldShadows","Sombras del mundo","Solo actúan con efectos remasterizados; desactivarlas reduce la carga gráfica.","Gráficos avanzados","off|Desactivadas;soft|Suaves;full|Completas");
        add("Video.AllowTearing","Permitir desgarro de imagen","Puede reducir latencia a cambio de cortes visibles. Android o el controlador pueden seguir sincronizando.","Gráficos avanzados","");
        add("Audio.MasterVolume","Volumen general","Ajusta toda la mezcla del juego de 0 a 100, sin cambiar el volumen del sistema.","Audio","");
        add("Audio.MusicVolume","Volumen de música","Ajusta la música sin alterar los efectos.","Audio","");
        add("Audio.EffectsVolume","Volumen de efectos","Ajusta motores, nitro, voces y efectos. Bájalo si dominan sobre la música.","Audio","");
        add("Input.RumbleEnabled","Vibración del mando","Envía los pulsos del juego solo al mando USB o Bluetooth compatible. El teléfono no vibra.","Mandos","");
        add("Input.RumbleProfile","Intensidad de vibración","Ligera reduce la intensidad; fuerte conserva la amplitud del motor. Sin control de amplitud, el mando usa su intensidad predeterminada.","Mandos","light|Ligera;balanced|Equilibrada;strong|Fuerte");
        String[] suffix={"A","B","X","Y","Start","LeftStick","RightStick","LeftShoulder","RightShoulder","DpadUp","DpadDown","DpadLeft","DpadRight","LeftTrigger","RightTrigger","RightStickUp","RightStickDown","RightStickLeft","RightStickRight"};
        String[] names={"Botón A","Botón B","Botón X","Botón Y","Inicio","Pulsar palanca izquierda","Pulsar palanca derecha","Hombro izquierdo","Hombro derecho","Cruceta arriba","Cruceta abajo","Cruceta izquierda","Cruceta derecha","Gatillo izquierdo","Gatillo derecho","Palanca derecha arriba","Palanca derecha abajo","Palanca derecha izquierda","Palanca derecha derecha"};
        String actions="none|Sin asignar;a|A;b|B;z|Z;start|Inicio;l|L;r|R;dpad_up|Cruceta ↑;dpad_down|Cruceta ↓;dpad_left|Cruceta ←;dpad_right|Cruceta →;c_up|C ↑;c_down|C ↓;c_left|C ←;c_right|C →";
        for(int i=0;i<suffix.length;i++) add("Input.Controller"+suffix[i],names[i],"Asigna una entrada del mando físico a un botón N64. La palanca izquierda dirige el vehículo.","Asignación de mandos",actions);
        add("Camera.Obstruction","Evitar paredes","La cámara moderna evita obstáculos. Se aplica al cargar la siguiente carrera.","Cámara y juego","observe|Cámara original;modern|Evitar paredes");
        add("Camera.Comfort","Movimiento de cámara","Reducido suaviza sacudidas con la cámara moderna; se aplica en la siguiente carrera.","Cámara y juego","authored|Original;reduced|Reducido");
        add("Gameplay.SimulationCadence","Cadencia de simulación","Cambia el ritmo interno y puede alterar el comportamiento. Para más fluidez visual usa primero interpolación.","Cámara y juego","original|Original;enhanced|Mejorada (experimental)");
        add("Gameplay.MenuLanguages","Idiomas del juego","Muestra los idiomas que ya contiene la ROM. No añade una traducción española a sus textos.","Cámara y juego","all|Todos los disponibles;authentic|Originales de la región");
        add("Enhancements.Speedometer","Velocímetro","Muestra la velocidad del vehículo; ocultar HUD también lo oculta.","Cámara y juego","0|Desactivado;1|Millas por hora;2|Kilómetros por hora");
        add("Enhancements.DrawDistance","Distancia de dibujado (%)","Aumenta la distancia visible de escenarios y objetos; valores altos consumen más GPU.","Cámara y juego","");
        add("Enhancements.LodBias","Detalle de modelos","Mantiene modelos detallados a mayor distancia.","Cámara y juego","0|Original;1|Alto;2|Máximo");
        add("Enhancements.AIDifficulty","Dificultad de rivales","Modifica la velocidad de los rivales de la CPU; requiere reiniciar.","Cámara y juego","original|Original;hard|Difícil;brutal|Extrema");
        add("Enhancements.AdventureParty","Aventura multijugador","Permite de dos a cuatro jugadores en Aventura. Los mandos remotos ocupan plazas locales.","Cámara y juego","");
        add("Content.BonusRacers","Bosses y corredores extra","Truco exclusivamente local, desactivado por defecto. Muestra Taj, Wizpig y Terry con escala ajustada en la selección; no borra tu progreso y se desactiva al entrar al P2P online.","Trucos","");
        add("Content.PacksEnabled","Mods y texturas personalizados","Activa los paquetes ZIP instalados en la carpeta privada mods/. Los cambios de contenido se cargan al reiniciar el juego.","Mods y texturas","");
    }
}
