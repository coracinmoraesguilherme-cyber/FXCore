package bz.fxcore.modules.chat;

public class ChatChannel {
   private String name;
   private String command;
   private String format;
   private double radius;
   private int permissionLevel;
   private double slow;

   public ChatChannel(String name, String command, String format, double radius, int permissionLevel, double slow) {
      this.name = name;
      this.command = command;
      this.format = format;
      this.radius = radius;
      this.permissionLevel = permissionLevel;
      this.slow = slow;
   }

   public String getName() {
      return this.name;
   }

   public String getCommand() {
      return this.command;
   }

   public String getFormat() {
      return this.format;
   }

   public double getRadius() {
      return this.radius;
   }

   public int getPermissionLevel() {
      return this.permissionLevel;
   }

   public double getSlow() {
      return this.slow;
   }

   public void setSlow(double slow) {
      this.slow = slow;
   }
}
