.method private getShortcuts()V
    .locals 8

    invoke-virtual {p0}, Lorg/rbmain/ui/ActionBar/BaseFragment;->getParentActivity()Landroid/app/Activity;
    move-result-object v0
    instance-of v1, v0, Lorg/rbmain/ui/LaunchActivity;
    if-eqz v1, :return
    check-cast v0, Lorg/rbmain/ui/LaunchActivity;
    invoke-virtual {v0}, Lorg/rbmain/ui/LaunchActivity;->getAppPreferences()Lir/resaneh1/iptv/helper/AppPreferences;
    move-result-object v0

    iget-object v1, p0, Lir/resaneh1/iptv/activity/MainTabFragment;->shortcuts:Ljava/util/ArrayList;
    invoke-virtual {v1}, Ljava/util/ArrayList;->clear()V
    iget-object v1, p0, Lir/resaneh1/iptv/activity/MainTabFragment;->btnRetry:Lir/appp/vod/ui/customViews/VodLoadingCell;
    const/16 v2, 0x8
    invoke-virtual {v1, v2}, Landroid/view/View;->setVisibility(I)V

    const/4 v2, 0x0
    :try_start_0
    invoke-virtual {v0}, Lir/resaneh1/iptv/helper/AppPreferences;->getShortcuts()Ljava/util/ArrayList;
    move-result-object v2
    :try_end_0
    .catch Ljava/lang/Exception; {:try_start_0 .. :try_end_0} :catch_0
    goto :cached
    :catch_0
    move-exception v1
    const/4 v2, 0x0
    :cached
    invoke-static {v2}, Lir/resaneh1/iptv/activity/StandaloneShortcuts;->sanitize(Ljava/util/ArrayList;)Ljava/util/ArrayList;
    move-result-object v2
    invoke-virtual {v2}, Ljava/util/ArrayList;->isEmpty()Z
    move-result v3
    if-eqz v3, :show
    invoke-static {}, Lir/resaneh1/iptv/activity/StandaloneShortcuts;->fallback()Ljava/util/ArrayList;
    move-result-object v2
    :show
    iget-object v1, p0, Lir/resaneh1/iptv/activity/MainTabFragment;->shortcuts:Ljava/util/ArrayList;
    invoke-virtual {v1, v2}, Ljava/util/ArrayList;->addAll(Ljava/util/Collection;)Z
    iget-object v1, p0, Lir/resaneh1/iptv/activity/MainTabFragment;->adapter:Lir/resaneh1/iptv/activity/MainTabFragment$TabsAdapter;
    invoke-virtual {v1}, Lir/resaneh1/iptv/activity/MainTabFragment$TabsAdapter;->notifyDataSetChanged()V
    iget-object v1, p0, Lir/resaneh1/iptv/activity/MainTabFragment;->shortcutsListView:Lorg/rbmain/ui/Components/RecyclerListView;
    new-instance v2, Lir/resaneh1/iptv/activity/MainTabFragment$$ExternalSyntheticLambda3;
    invoke-direct {v2, p0}, Lir/resaneh1/iptv/activity/MainTabFragment$$ExternalSyntheticLambda3;-><init>(Lir/resaneh1/iptv/activity/MainTabFragment;)V
    invoke-virtual {v1, v2}, Landroid/view/View;->post(Ljava/lang/Runnable;)Z

    const-wide/16 v1, 0x0
    :try_start_age
    invoke-virtual {v0}, Lir/resaneh1/iptv/helper/AppPreferences;->getLastShortcutsUpdateTime()J
    move-result-wide v1
    :try_end_age
    .catch Ljava/lang/Exception; {:try_start_age .. :try_end_age} :age_error
    goto :age_ready
    :age_error
    move-exception v6
    const-wide/16 v1, 0x0
    :age_ready
    invoke-static {}, Ljava/lang/System;->currentTimeMillis()J
    move-result-wide v4
    sub-long/2addr v4, v1
    sget-boolean v1, Lir/resaneh1/iptv/logger/MyLog;->isDebugAble:Z
    if-eqz v1, :normal
    const-wide/16 v1, 0x2710
    goto :age
    :normal
    const-wide/32 v1, 0x36ee80
    :age
    cmp-long v6, v4, v1
    if-gez v6, :request
    if-eqz v3, :return
    :request
    :try_start_request
    iget v1, p0, Lorg/rbmain/ui/ActionBar/BaseFragment;->currentAccount:I
    invoke-static {v1}, Lir/resaneh1/iptv/apiMessanger/ApiRequestMessangerRx;->getInstance(I)Lir/resaneh1/iptv/apiMessanger/ApiRequestMessangerRx;
    move-result-object v1
    new-instance v2, LandroidMessenger/model/GetShortcutsInput;
    invoke-direct {v2}, LandroidMessenger/model/GetShortcutsInput;-><init>()V
    invoke-virtual {v1, v2}, Lir/resaneh1/iptv/apiMessanger/ApiRequestMessangerRx;->getShortcuts(LandroidMessenger/model/GetShortcutsInput;)Lio/reactivex/Observable;
    move-result-object v1
    const-wide/16 v4, 0xc
    sget-object v6, Ljava/util/concurrent/TimeUnit;->SECONDS:Ljava/util/concurrent/TimeUnit;
    invoke-virtual {v1, v4, v5, v6}, Lio/reactivex/Observable;->timeout(JLjava/util/concurrent/TimeUnit;)Lio/reactivex/Observable;
    move-result-object v1
    invoke-static {}, Lio/reactivex/android/schedulers/AndroidSchedulers;->mainThread()Lio/reactivex/Scheduler;
    move-result-object v2
    invoke-virtual {v1, v2}, Lio/reactivex/Observable;->observeOn(Lio/reactivex/Scheduler;)Lio/reactivex/Observable;
    move-result-object v1
    new-instance v2, Lir/resaneh1/iptv/activity/MainTabFragment$8;
    invoke-direct {v2, p0, v0, v3}, Lir/resaneh1/iptv/activity/MainTabFragment$8;-><init>(Lir/resaneh1/iptv/activity/MainTabFragment;Lir/resaneh1/iptv/helper/AppPreferences;Z)V
    invoke-virtual {v1, v2}, Lio/reactivex/Observable;->subscribeWith(Lio/reactivex/Observer;)Lio/reactivex/Observer;
    move-result-object v0
    check-cast v0, Lio/reactivex/observers/DisposableObserver;
    iget-object v1, p0, Lorg/rbmain/ui/ActionBar/BaseFragment;->compositeDisposable:Lio/reactivex/disposables/CompositeDisposable;
    invoke-virtual {v1, v0}, Lio/reactivex/disposables/CompositeDisposable;->add(Lio/reactivex/disposables/Disposable;)Z
    :try_end_request
    .catch Ljava/lang/Exception; {:try_start_request .. :try_end_request} :request_error
    goto :return
    :request_error
    move-exception v0
    :return
    return-void
.end method
