.method private synthetic lambda$selectPosition$4(I)V
    .locals 2
    if-gez p1, :valid
    return-void
    :valid
    iget-object v0, p0, Lir/resaneh1/iptv/activity/MainTabFragment;->shortcuts:Ljava/util/ArrayList;
    invoke-virtual {v0}, Ljava/util/ArrayList;->size()I
    move-result v1
    if-lt p1, v1, :get
    return-void
    :get
    invoke-virtual {v0, p1}, Ljava/util/ArrayList;->get(I)Ljava/lang/Object;
    move-result-object v0
    check-cast v0, LandroidMessenger/model/Shortcut;
    invoke-direct {p0, v0, p1}, Lir/resaneh1/iptv/activity/MainTabFragment;->onShortcutClick(LandroidMessenger/model/Shortcut;I)V
    return-void
.end method
