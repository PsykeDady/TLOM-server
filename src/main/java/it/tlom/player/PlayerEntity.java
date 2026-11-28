package it.tlom.player;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Column;
import jakarta.persistence.Table;

@Entity
@Table(name = "players")
public class PlayerEntity {
    @Id
    String id;
    @Column(name = "auth_issuer") String authenticationIssuer;
    @Column(name = "auth_subject") String authenticationSubject;
    @Column(name = "display_name") String displayName;
    String locale;
    @Column(name = "avatar_body") String avatarBody;
    @Column(name = "avatar_eyes") String avatarEyes;
    @Column(name = "avatar_top") String avatarTop;
    @Column(name = "avatar_hair") String avatarHair;
    @Column(name = "avatar_hair_style") String avatarHairStyle;
    @Column(name = "avatar_face_hair") String avatarFaceHair;
    @Column(name = "avatar_hair_color") String avatarHairColor;
    @Column(name = "avatar_skin") String avatarSkin;
    @Column(name = "avatar_hat") String avatarHat;
    @Column(name = "avatar_lower") String avatarLower;
    @Column(name = "avatar_shoes") String avatarShoes;
    @Column(name = "avatar_weapon") String avatarWeapon;
    String revision;

    protected PlayerEntity() { }

    PlayerEntity(Player player, String authenticationIssuer, String authenticationSubject) {
        id = player.id();
        this.authenticationIssuer = authenticationIssuer;
        this.authenticationSubject = authenticationSubject;
        displayName = player.displayName();
        locale = player.locale();
        avatarBody = player.avatar().body();
        avatarEyes = player.avatar().eyes();
        avatarTop = player.avatar().top();
        avatarHair = player.avatar().hair();
        avatarHairStyle = player.avatar().hairStyle();
        avatarFaceHair = player.avatar().faceHair();
        avatarHairColor = player.avatar().hairColor();
        avatarSkin = player.avatar().skin();
        avatarHat = player.avatar().hat();
        avatarLower = player.avatar().lower();
        avatarShoes = player.avatar().shoes();
        avatarWeapon = player.avatar().weapon();
        revision = player.revision();
    }

    Player toModel() {
        return new Player(id, displayName, locale, new Player.Avatar(
                avatarBody, avatarEyes, avatarTop, avatarHair,
                avatarHairStyle, avatarFaceHair, avatarHairColor, avatarSkin,
                avatarHat, avatarLower, avatarShoes, avatarWeapon), revision);
    }
}