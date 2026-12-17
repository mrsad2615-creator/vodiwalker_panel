    .line 106
    iget-object v0, p1, LandroidMessenger/model/Shortcut;->icon_url:Ljava/lang/String;
    const/4 v1, 0x0
    invoke-static {v0}, Landroid/text/TextUtils;->isEmpty(Ljava/lang/CharSequence;)Z
    move-result v2
    if-nez v2, :standalone_local
    iget-object v2, p0, Lir/resaneh1/iptv/activity/ItemTabView;->iconView:Lorg/rbmain/ui/Components/BackupImageView;
    invoke-virtual {v2, v0, v1, v1}, Lorg/rbmain/ui/Components/BackupImageView;->setImage(Ljava/lang/String;Ljava/lang/String;Landroid/graphics/drawable/Drawable;)V
    goto :cond_1
    :standalone_local
    invoke-static {p1}, Lir/resaneh1/iptv/activity/StandaloneShortcuts;->icon(LandroidMessenger/model/Shortcut;)I
    move-result v2
    iget-object v0, p0, Lir/resaneh1/iptv/activity/ItemTabView;->iconView:Lorg/rbmain/ui/Components/BackupImageView;
    if-eqz v2, :standalone_clear
    const v3, -0xc0b7b5
    :try_start_standalone_icon
    invoke-virtual {v0, v2, v3}, Lorg/rbmain/ui/Components/BackupImageView;->setImageResource(II)V
    :try_end_standalone_icon
    .catch Ljava/lang/Exception; {:try_start_standalone_icon .. :try_end_standalone_icon} :standalone_icon_error
    goto :cond_1
    :standalone_icon_error
    move-exception v3
    :standalone_clear
    invoke-virtual {v0, v1}, Lorg/rbmain/ui/Components/BackupImageView;->setImageDrawable(Landroid/graphics/drawable/Drawable;)V
    .line 109
    :cond_1
