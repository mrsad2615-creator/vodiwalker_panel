.method private showRetry()V
    .locals 2
    iget-object v0, p0, Lir/resaneh1/iptv/activity/MainTabFragment;->shortcuts:Ljava/util/ArrayList;
    invoke-virtual {v0}, Ljava/util/ArrayList;->isEmpty()Z
    move-result v0
    if-nez v0, :show
    iget-object v0, p0, Lir/resaneh1/iptv/activity/MainTabFragment;->btnRetry:Lir/appp/vod/ui/customViews/VodLoadingCell;
    const/16 v1, 0x8
    invoke-virtual {v0, v1}, Landroid/view/View;->setVisibility(I)V
    return-void
    :show
    iget-object v0, p0, Lir/resaneh1/iptv/activity/MainTabFragment;->btnRetry:Lir/appp/vod/ui/customViews/VodLoadingCell;
    const/4 v1, 0x0
    invoke-virtual {v0, v1}, Landroid/view/View;->setVisibility(I)V
    iget-object v0, p0, Lir/resaneh1/iptv/activity/MainTabFragment;->btnRetry:Lir/appp/vod/ui/customViews/VodLoadingCell;
    sget-object v1, Lir/appp/vod/ui/customViews/VodLoadingCell$LoadingMode;->RETRY:Lir/appp/vod/ui/customViews/VodLoadingCell$LoadingMode;
    invoke-virtual {v0, v1}, Lir/appp/vod/ui/customViews/VodLoadingCell;->setMode(Lir/appp/vod/ui/customViews/VodLoadingCell$LoadingMode;)V
    return-void
.end method
