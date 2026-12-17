.method public onNext(Lir/resaneh1/iptv/model/MessangerOutput;)V
    .locals 5
    .annotation system Ldalvik/annotation/Signature;
        value = { "(", "Lir/resaneh1/iptv/model/MessangerOutput<", "LandroidMessenger/model/GetShortcutsOutput;", ">;)V" }
    .end annotation

    iget-object v0, p0, Lir/resaneh1/iptv/activity/MainTabFragment$8;->this$0:Lir/resaneh1/iptv/activity/MainTabFragment;
    invoke-static {v0}, Lir/resaneh1/iptv/activity/MainTabFragment;->access$2300(Lir/resaneh1/iptv/activity/MainTabFragment;)Lir/appp/vod/ui/customViews/VodLoadingCell;
    move-result-object v0
    const/16 v2, 0x8
    invoke-virtual {v0, v2}, Landroid/view/View;->setVisibility(I)V

    invoke-static {p1}, Lir/resaneh1/iptv/activity/StandaloneShortcuts;->output(Lir/resaneh1/iptv/model/MessangerOutput;)Ljava/util/ArrayList;
    move-result-object v1
    invoke-virtual {v1}, Ljava/util/ArrayList;->isEmpty()Z
    move-result v0
    if-nez v0, :return
    iget-object v0, p0, Lir/resaneh1/iptv/activity/MainTabFragment$8;->val$appPreferences:Lir/resaneh1/iptv/helper/AppPreferences;
    invoke-virtual {v0, v1}, Lir/resaneh1/iptv/helper/AppPreferences;->saveShortcuts(Ljava/util/ArrayList;)V

    iget-boolean v0, p0, Lir/resaneh1/iptv/activity/MainTabFragment$8;->val$emptyList:Z
    if-eqz v0, :return
    iget-object p1, p0, Lir/resaneh1/iptv/activity/MainTabFragment$8;->this$0:Lir/resaneh1/iptv/activity/MainTabFragment;
    invoke-static {p1}, Lir/resaneh1/iptv/activity/MainTabFragment;->access$2400(Lir/resaneh1/iptv/activity/MainTabFragment;)Ljava/util/ArrayList;
    move-result-object v0
    invoke-static {p1}, Lir/resaneh1/iptv/activity/MainTabFragment;->access$400(Lir/resaneh1/iptv/activity/MainTabFragment;)I
    move-result v2
    const/4 v4, 0x0
    if-ltz v2, :default
    invoke-virtual {v0}, Ljava/util/ArrayList;->size()I
    move-result v3
    if-ge v2, v3, :default
    invoke-virtual {v0, v2}, Ljava/util/ArrayList;->get(I)Ljava/lang/Object;
    move-result-object v2
    check-cast v2, LandroidMessenger/model/Shortcut;
    invoke-static {v1, v2}, Lir/resaneh1/iptv/activity/StandaloneShortcuts;->position(Ljava/util/ArrayList;LandroidMessenger/model/Shortcut;)I
    move-result v2
    if-ltz v2, :default
    move v4, v2
    :default
    invoke-virtual {v0}, Ljava/util/ArrayList;->clear()V
    invoke-virtual {v0, v1}, Ljava/util/ArrayList;->addAll(Ljava/util/Collection;)Z
    invoke-static {p1}, Lir/resaneh1/iptv/activity/MainTabFragment;->access$200(Lir/resaneh1/iptv/activity/MainTabFragment;)Lir/resaneh1/iptv/activity/MainTabFragment$TabsAdapter;
    move-result-object v0
    invoke-virtual {v0}, Lir/resaneh1/iptv/activity/MainTabFragment$TabsAdapter;->notifyDataSetChanged()V
    invoke-static {p1}, Lir/resaneh1/iptv/activity/MainTabFragment;->access$000(Lir/resaneh1/iptv/activity/MainTabFragment;)Lorg/rbmain/ui/Components/RecyclerListView;
    move-result-object v0
    new-instance v1, Lir/resaneh1/iptv/activity/MainTabFragment$$ExternalSyntheticLambda2;
    invoke-direct {v1, p1, v4}, Lir/resaneh1/iptv/activity/MainTabFragment$$ExternalSyntheticLambda2;-><init>(Lir/resaneh1/iptv/activity/MainTabFragment;I)V
    invoke-virtual {v0, v1}, Landroid/view/View;->post(Ljava/lang/Runnable;)Z
    :return
    return-void
.end method
