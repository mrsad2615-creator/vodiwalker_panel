.method public isMessengerTabsSelected()Z
    .locals 3
    iget v0, p0, Lir/resaneh1/iptv/activity/MainTabFragment;->selectedShortcutPosition:I
    const/4 v1, -0x1
    const/4 v2, 0x1
    if-eq v0, v1, :initial
    iget v1, p0, Lir/resaneh1/iptv/activity/MainTabFragment;->messengerPosition:I
    if-gez v1, :valid
    goto :no
    :valid
    if-eq v0, v1, :initial
    :no
    const/4 v2, 0x0
    return v2
    :initial
    return v2
.end method
