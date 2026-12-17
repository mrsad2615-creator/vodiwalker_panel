.method private synthetic lambda$getShortcuts$3()V
    .locals 3
    iget v0, p0, Lir/resaneh1/iptv/activity/MainTabFragment;->selectedShortcutPosition:I
    if-ltz v0, :default
    iget-object v1, p0, Lir/resaneh1/iptv/activity/MainTabFragment;->shortcuts:Ljava/util/ArrayList;
    invoke-virtual {v1}, Ljava/util/ArrayList;->size()I
    move-result v2
    if-lt v0, v2, :select
    :default
    const/4 v0, 0x0
    :select
    invoke-direct {p0, v0}, Lir/resaneh1/iptv/activity/MainTabFragment;->selectPosition(I)V
    return-void
.end method
