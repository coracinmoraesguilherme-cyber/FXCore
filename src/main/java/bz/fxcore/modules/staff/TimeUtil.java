package bz.fxcore.modules.staff;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class TimeUtil {
   /** Retorno de parseTime para punição permanente. */
   public static final long PERMANENT = -1L;
   /** Retorno de parseTime quando o texto não é um tempo válido (nunca vira punição). */
   public static final long INVALID = -2L;
   private static final long MAX_MILLIS = 10L * 365L * 24L * 60L * 60L * 1000L;
   private static final Pattern PART = Pattern.compile("(\\d+)([smhdw])");
   private static final Pattern STRICT = Pattern.compile("(?:\\d+[smhdw])+", Pattern.CASE_INSENSITIVE);

   private static boolean isPermanent(String text) {
      return text.equalsIgnoreCase("perm") || text.equalsIgnoreCase("perma") || text.equalsIgnoreCase("permanente");
   }

   /** true para "perm" ou combinações com unidade, como 30m, 2h, 7d, 1d12h (número puro NÃO conta). */
   public static boolean looksLikeDuration(String input) {
      return input != null && (isPermanent(input) || STRICT.matcher(input).matches());
   }

   /**
    * Converte o texto em milissegundos. Aceita perm, número puro (minutos) e combinações como 30m, 2h, 7d, 1w, 1d12h30m.
    * Retorna PERMANENT (-1) para perm e INVALID (-2) para qualquer texto que não faça sentido (ou acima de 10 anos).
    */
   public static long parseTime(String input) {
      if (input == null) {
         return INVALID;
      }

      String text = input.trim().toLowerCase();
      if (text.isEmpty()) {
         return INVALID;
      }

      if (isPermanent(text)) {
         return PERMANENT;
      }

      try {
         long total = 0L;
         if (text.matches("\\d+")) {
            total = Math.multiplyExact(Long.parseLong(text), 60_000L);
         } else if (STRICT.matcher(text).matches()) {
            Matcher matcher = PART.matcher(text);
            while (matcher.find()) {
               long value = Long.parseLong(matcher.group(1));
               long unit = switch (matcher.group(2).charAt(0)) {
                  case 's' -> 1_000L;
                  case 'm' -> 60_000L;
                  case 'h' -> 3_600_000L;
                  case 'd' -> 86_400_000L;
                  default -> 604_800_000L;
               };
               total = Math.addExact(total, Math.multiplyExact(value, unit));
            }
         } else {
            return INVALID;
         }

         return total > 0L && total <= MAX_MILLIS ? total : INVALID;
      } catch (ArithmeticException | NumberFormatException e) {
         return INVALID;
      }
   }

   public static String formatTime(long millis) {
      if (millis != Long.MAX_VALUE && millis >= 0L) {
         long seconds = millis / 1000L % 60L;
         long minutes = millis / 60000L % 60L;
         long hours = millis / 3600000L % 24L;
         long days = millis / 86400000L;
         if (days > 0L) {
            return days + "d " + hours + "h";
         } else if (hours > 0L) {
            return hours + "h " + minutes + "m";
         } else {
            return minutes > 0L ? minutes + "m " + seconds + "s" : seconds + "s";
         }
      } else {
         return "Permanente";
      }
   }
}
