.class public final Lir/resaneh1/iptv/activity/StandaloneShortcuts;
.super Ljava/lang/Object;

.method private constructor <init>()V
    .locals 0
    invoke-direct {p0}, Ljava/lang/Object;-><init>()V
    return-void
.end method

.method public static sanitize(Ljava/util/ArrayList;)Ljava/util/ArrayList;
    .locals 5
    new-instance v0, Ljava/util/ArrayList;
    invoke-direct {v0}, Ljava/util/ArrayList;-><init>()V
    if-eqz p0, :done
    invoke-virtual {p0}, Ljava/util/ArrayList;->iterator()Ljava/util/Iterator;
    move-result-object v1
    :loop
    invoke-interface {v1}, Ljava/util/Iterator;->hasNext()Z
    move-result v2
    if-nez v2, :item
    return-object v0
    :item
    invoke-interface {v1}, Ljava/util/Iterator;->next()Ljava/lang/Object;
    move-result-object v2
    instance-of v3, v2, LandroidMessenger/model/Shortcut;
    if-eqz v3, :loop
    check-cast v2, LandroidMessenger/model/Shortcut;
    iget-object v3, v2, LandroidMessenger/model/Shortcut;->type:LandroidMessenger/model/Shortcut$Type;
    sget-object v4, LandroidMessenger/model/Shortcut$Type;->Static:LandroidMessenger/model/Shortcut$Type;
    if-ne v3, v4, :link
    iget-object v3, v2, LandroidMessenger/model/Shortcut;->static_code:LandroidMessenger/model/Shortcut$StaticCode;
    sget-object v4, LandroidMessenger/model/Shortcut$StaticCode;->Home:LandroidMessenger/model/Shortcut$StaticCode;
    if-eq v3, v4, :add
    sget-object v4, LandroidMessenger/model/Shortcut$StaticCode;->Messenger:LandroidMessenger/model/Shortcut$StaticCode;
    if-eq v3, v4, :add
    sget-object v4, LandroidMessenger/model/Shortcut$StaticCode;->Social:LandroidMessenger/model/Shortcut$StaticCode;
    if-eq v3, v4, :add
    goto :loop
    :link
    sget-object v4, LandroidMessenger/model/Shortcut$Type;->Link:LandroidMessenger/model/Shortcut$Type;
    if-ne v3, v4, :loop
    iget-object v3, v2, LandroidMessenger/model/Shortcut;->link_data:LandroidMessenger/model/ShortcutLinkData;
    if-eqz v3, :loop
    iget-object v4, v3, LandroidMessenger/model/ShortcutLinkData;->type:LandroidMessenger/model/ShortcutLinkData$Type;
    sget-object v3, LandroidMessenger/model/ShortcutLinkData$Type;->page:LandroidMessenger/model/ShortcutLinkData$Type;
    if-eq v4, v3, :page
    sget-object v3, LandroidMessenger/model/ShortcutLinkData$Type;->inlineopenurl:LandroidMessenger/model/ShortcutLinkData$Type;
    if-eq v4, v3, :inline
    sget-object v3, LandroidMessenger/model/ShortcutLinkData$Type;->barcodescan:LandroidMessenger/model/ShortcutLinkData$Type;
    if-eq v4, v3, :barcode
    goto :loop
    :page
    iget-object v3, v2, LandroidMessenger/model/Shortcut;->link_data:LandroidMessenger/model/ShortcutLinkData;
    iget-object v3, v3, LandroidMessenger/model/ShortcutLinkData;->page:Ljava/lang/String;
    invoke-static {v3}, Landroid/text/TextUtils;->isEmpty(Ljava/lang/CharSequence;)Z
    move-result v3
    if-nez v3, :loop
    goto :add
    :inline
    iget-object v3, v2, LandroidMessenger/model/Shortcut;->link_data:LandroidMessenger/model/ShortcutLinkData;
    iget-object v3, v3, LandroidMessenger/model/ShortcutLinkData;->inline_open_url_data:Ljava/lang/String;
    invoke-static {v3}, Landroid/text/TextUtils;->isEmpty(Ljava/lang/CharSequence;)Z
    move-result v3
    if-nez v3, :loop
    goto :add
    :barcode
    iget-object v3, v2, LandroidMessenger/model/Shortcut;->link_data:LandroidMessenger/model/ShortcutLinkData;
    iget-object v3, v3, LandroidMessenger/model/ShortcutLinkData;->barcodescan_data:Lir/resaneh1/iptv/model/Link$BarcodescanData;
    if-eqz v3, :loop
    :add
    invoke-static {v2}, Lir/resaneh1/iptv/activity/StandaloneShortcuts;->title(LandroidMessenger/model/Shortcut;)Ljava/lang/String;
    move-result-object v3
    iput-object v3, v2, LandroidMessenger/model/Shortcut;->title:Ljava/lang/String;
    invoke-virtual {v0, v2}, Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z
    goto :loop
    :done
    return-object v0
.end method

.method public static title(LandroidMessenger/model/Shortcut;)Ljava/lang/String;
    .locals 2
    iget-object v0, p0, LandroidMessenger/model/Shortcut;->title:Ljava/lang/String;
    invoke-static {v0}, Landroid/text/TextUtils;->isEmpty(Ljava/lang/CharSequence;)Z
    move-result v1
    if-eqz v1, :original
    iget-object v0, p0, LandroidMessenger/model/Shortcut;->type:LandroidMessenger/model/Shortcut$Type;
    sget-object v1, LandroidMessenger/model/Shortcut$Type;->Static:LandroidMessenger/model/Shortcut$Type;
    if-ne v0, v1, :generic
    iget-object v0, p0, LandroidMessenger/model/Shortcut;->static_code:LandroidMessenger/model/Shortcut$StaticCode;
    sget-object v1, LandroidMessenger/model/Shortcut$StaticCode;->Home:LandroidMessenger/model/Shortcut$StaticCode;
    if-eq v0, v1, :home
    sget-object v1, LandroidMessenger/model/Shortcut$StaticCode;->Messenger:LandroidMessenger/model/Shortcut$StaticCode;
    if-eq v0, v1, :messenger
    sget-object v1, LandroidMessenger/model/Shortcut$StaticCode;->Social:LandroidMessenger/model/Shortcut$StaticCode;
    if-eq v0, v1, :social
    :generic
    const-string v0, "\u0628\u062e\u0634"
    return-object v0
    :home
    const-string v0, "\u062e\u0627\u0646\u0647"
    return-object v0
    :messenger
    const-string v0, "\u067e\u06cc\u0627\u0645\u200c\u0647\u0627"
    return-object v0
    :social
    const-string v0, "\u0627\u06a9\u062a\u0634\u0627\u0641"
    return-object v0
    :original
    return-object v0
.end method

.method public static output(Lir/resaneh1/iptv/model/MessangerOutput;)Ljava/util/ArrayList;
    .locals 2
    if-eqz p0, :empty
    iget-object v0, p0, Lir/resaneh1/iptv/model/MessangerOutput;->data:Ljava/lang/Object;
    instance-of v1, v0, LandroidMessenger/model/GetShortcutsOutput;
    if-eqz v1, :empty
    check-cast v0, LandroidMessenger/model/GetShortcutsOutput;
    iget-object v0, v0, LandroidMessenger/model/GetShortcutsOutput;->shortcuts:Ljava/util/ArrayList;
    invoke-static {v0}, Lir/resaneh1/iptv/activity/StandaloneShortcuts;->sanitize(Ljava/util/ArrayList;)Ljava/util/ArrayList;
    move-result-object v0
    return-object v0
    :empty
    const/4 v0, 0x0
    invoke-static {v0}, Lir/resaneh1/iptv/activity/StandaloneShortcuts;->sanitize(Ljava/util/ArrayList;)Ljava/util/ArrayList;
    move-result-object v0
    return-object v0
.end method

.method public static fallback()Ljava/util/ArrayList;
    .locals 3
    new-instance v0, Ljava/util/ArrayList;
    invoke-direct {v0}, Ljava/util/ArrayList;-><init>()V
    new-instance v1, LandroidMessenger/model/Shortcut;
    invoke-direct {v1}, LandroidMessenger/model/Shortcut;-><init>()V
    sget-object v2, LandroidMessenger/model/Shortcut$Type;->Static:LandroidMessenger/model/Shortcut$Type;
    iput-object v2, v1, LandroidMessenger/model/Shortcut;->type:LandroidMessenger/model/Shortcut$Type;
    sget-object v2, LandroidMessenger/model/Shortcut$StaticCode;->Home:LandroidMessenger/model/Shortcut$StaticCode;
    iput-object v2, v1, LandroidMessenger/model/Shortcut;->static_code:LandroidMessenger/model/Shortcut$StaticCode;
    const-string v2, "standalone-home"
    iput-object v2, v1, LandroidMessenger/model/Shortcut;->id:Ljava/lang/String;
    const-string v2, "\u062e\u0627\u0646\u0647"
    iput-object v2, v1, LandroidMessenger/model/Shortcut;->title:Ljava/lang/String;
    invoke-virtual {v0, v1}, Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z
    new-instance v1, LandroidMessenger/model/Shortcut;
    invoke-direct {v1}, LandroidMessenger/model/Shortcut;-><init>()V
    sget-object v2, LandroidMessenger/model/Shortcut$Type;->Static:LandroidMessenger/model/Shortcut$Type;
    iput-object v2, v1, LandroidMessenger/model/Shortcut;->type:LandroidMessenger/model/Shortcut$Type;
    sget-object v2, LandroidMessenger/model/Shortcut$StaticCode;->Messenger:LandroidMessenger/model/Shortcut$StaticCode;
    iput-object v2, v1, LandroidMessenger/model/Shortcut;->static_code:LandroidMessenger/model/Shortcut$StaticCode;
    const-string v2, "standalone-messenger"
    iput-object v2, v1, LandroidMessenger/model/Shortcut;->id:Ljava/lang/String;
    const-string v2, "\u067e\u06cc\u0627\u0645\u200c\u0647\u0627"
    iput-object v2, v1, LandroidMessenger/model/Shortcut;->title:Ljava/lang/String;
    invoke-virtual {v0, v1}, Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z
    return-object v0
.end method

.method public static position(Ljava/util/ArrayList;LandroidMessenger/model/Shortcut;)I
    .locals 6
    const/4 v0, -0x1
    if-eqz p0, :done
    if-eqz p1, :done
    const/4 v1, 0x0
    :loop
    invoke-virtual {p0}, Ljava/util/ArrayList;->size()I
    move-result v2
    if-ge v1, v2, :done
    invoke-virtual {p0, v1}, Ljava/util/ArrayList;->get(I)Ljava/lang/Object;
    move-result-object v2
    instance-of v3, v2, LandroidMessenger/model/Shortcut;
    if-eqz v3, :next
    check-cast v2, LandroidMessenger/model/Shortcut;
    iget-object v3, p1, LandroidMessenger/model/Shortcut;->type:LandroidMessenger/model/Shortcut$Type;
    iget-object v4, v2, LandroidMessenger/model/Shortcut;->type:LandroidMessenger/model/Shortcut$Type;
    if-eq v3, v4, :type
    goto :next
    :type
    sget-object v4, LandroidMessenger/model/Shortcut$Type;->Static:LandroidMessenger/model/Shortcut$Type;
    if-ne v3, v4, :id
    iget-object v3, p1, LandroidMessenger/model/Shortcut;->static_code:LandroidMessenger/model/Shortcut$StaticCode;
    iget-object v4, v2, LandroidMessenger/model/Shortcut;->static_code:LandroidMessenger/model/Shortcut$StaticCode;
    if-eq v3, v4, :found
    goto :next
    :id
    iget-object v3, p1, LandroidMessenger/model/Shortcut;->id:Ljava/lang/String;
    invoke-static {v3}, Landroid/text/TextUtils;->isEmpty(Ljava/lang/CharSequence;)Z
    move-result v4
    if-nez v4, :title
    iget-object v4, v2, LandroidMessenger/model/Shortcut;->id:Ljava/lang/String;
    invoke-virtual {v3, v4}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
    move-result v4
    if-eqz v4, :next
    goto :found
    :title
    iget-object v3, p1, LandroidMessenger/model/Shortcut;->title:Ljava/lang/String;
    invoke-static {v3}, Landroid/text/TextUtils;->isEmpty(Ljava/lang/CharSequence;)Z
    move-result v4
    if-nez v4, :next
    iget-object v4, v2, LandroidMessenger/model/Shortcut;->title:Ljava/lang/String;
    invoke-virtual {v3, v4}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
    move-result v4
    if-eqz v4, :next
    :found
    return v1
    :next
    add-int/lit8 v1, v1, 0x1
    goto :loop
    :done
    return v0
.end method

.method public static icon(LandroidMessenger/model/Shortcut;)I
    .locals 2
    const/4 v0, 0x0
    if-eqz p0, :done
    iget-object v1, p0, LandroidMessenger/model/Shortcut;->type:LandroidMessenger/model/Shortcut$Type;
    sget-object v0, LandroidMessenger/model/Shortcut$Type;->Static:LandroidMessenger/model/Shortcut$Type;
    if-ne v1, v0, :none
    iget-object v1, p0, LandroidMessenger/model/Shortcut;->static_code:LandroidMessenger/model/Shortcut$StaticCode;
    sget-object v0, LandroidMessenger/model/Shortcut$StaticCode;->Home:LandroidMessenger/model/Shortcut$StaticCode;
    if-eq v1, v0, :home
    sget-object v0, LandroidMessenger/model/Shortcut$StaticCode;->Messenger:LandroidMessenger/model/Shortcut$StaticCode;
    if-eq v1, v0, :messenger
    :none
    const/4 v0, 0x0
    :done
    return v0
    :home
    const v0, 0x7f08036d
    return v0
    :messenger
    const v0, 0x7f08032f
    return v0
.end method
