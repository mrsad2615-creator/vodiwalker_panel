.method public getBulletinTopMargin()I
    .locals 2
    iget v0, p0, Lir/resaneh1/iptv/activity/MainTabFragment;->selectedShortcutPosition:I
    iget v1, p0, Lir/resaneh1/iptv/activity/MainTabFragment;->socialPosition:I
    if-ltz v1, :normal
    if-eq v0, v1, :social
    :normal
    const/16 v0, 0x30
    return v0
    :social
    const/16 v0, 0x50
    return v0
.end method
