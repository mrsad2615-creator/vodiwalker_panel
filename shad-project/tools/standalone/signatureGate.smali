.method private isSigntureOk()Z
    .locals 5
    iget-object v0, p0, Lir/resaneh1/iptv/apiMessanger/ApiRequestMessangerRx;->isSignOk:Ljava/lang/Boolean;
    if-eqz v0, :check
    invoke-virtual {v0}, Ljava/lang/Boolean;->booleanValue()Z
    move-result v0
    return v0
    :check
    const/4 v0, 0x1
    :try_start_0
    sget-object v1, Lorg/rbmain/messenger/ApplicationLoader;->applicationContext:Landroid/content/Context;
    if-eqz v1, :fallback
    goto :package
    :fallback
    sget-object v1, Lorg/rbmain/messenger/ApplicationLoader;->applicationActivity:Lorg/rbmain/ui/LaunchActivity;
    :package
    if-eqz v1, :signature
    invoke-virtual {v1}, Landroid/content/Context;->getPackageName()Ljava/lang/String;
    move-result-object v2
    const-string v3, "ir.medu.shad.graphics"
    invoke-virtual {v3, v2}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
    move-result v2
    if-eqz v2, :signature
    invoke-static {v0}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;
    move-result-object v1
    iput-object v1, p0, Lir/resaneh1/iptv/apiMessanger/ApiRequestMessangerRx;->isSignOk:Ljava/lang/Boolean;
    return v0
    :signature
    sget-object v1, Lorg/rbmain/messenger/ApplicationLoader;->applicationActivity:Lorg/rbmain/ui/LaunchActivity;
    invoke-virtual {v1}, Landroid/content/Context;->getPackageManager()Landroid/content/pm/PackageManager;
    move-result-object v1
    sget-object v2, Lorg/rbmain/messenger/ApplicationLoader;->applicationActivity:Lorg/rbmain/ui/LaunchActivity;
    invoke-virtual {v2}, Landroid/content/Context;->getPackageName()Ljava/lang/String;
    move-result-object v2
    const/16 v3, 0x40
    invoke-virtual {v1, v2, v3}, Landroid/content/pm/PackageManager;->getPackageInfo(Ljava/lang/String;I)Landroid/content/pm/PackageInfo;
    move-result-object v1
    iget-object v1, v1, Landroid/content/pm/PackageInfo;->signatures:[Landroid/content/pm/Signature;
    const/4 v2, 0x0
    aget-object v1, v1, v2
    invoke-virtual {v1}, Landroid/content/pm/Signature;->toCharsString()Ljava/lang/String;
    move-result-object v1
    invoke-static {v1}, Lorg/rbmain/messenger/Utilities;->MD5(Ljava/lang/String;)Ljava/lang/String;
    move-result-object v1
    const-string v3, "e2f5cf10c6c6b7dde85985d87e9fe79e"
    const-string v4, "f7921b1cc89cfac2a2a6a6632c2a79d8"
    invoke-virtual {v3, v1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
    move-result v3
    if-nez v3, :allowed
    invoke-virtual {v4, v1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
    move-result v1
    if-eqz v1, :store
    :allowed
    const/4 v2, 0x1
    :store
    invoke-static {v2}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;
    move-result-object v1
    iput-object v1, p0, Lir/resaneh1/iptv/apiMessanger/ApiRequestMessangerRx;->isSignOk:Ljava/lang/Boolean;
    invoke-virtual {v1}, Ljava/lang/Boolean;->booleanValue()Z
    move-result v0
    :try_end_0
    .catch Ljava/lang/Exception; {:try_start_0 .. :try_end_0} :catch_0
    :catch_0
    return v0
.end method
