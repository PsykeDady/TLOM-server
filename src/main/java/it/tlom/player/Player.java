package it.tlom.player;

public record Player(String id, String displayName, String locale, Avatar avatar, String revision) {
    public record Avatar(String body, String eyes, String top, String hair,
                         String hairStyle, String faceHair, String hairColor,
                         String skin, String hat, String lower, String shoes, String weapon) { }
}