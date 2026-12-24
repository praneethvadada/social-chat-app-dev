import 'dart:async';
import '../../utils/media_type.dart';
import 'dart:io';
import 'dart:typed_data';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:fluttertoast/fluttertoast.dart';
import 'package:video_player/video_player.dart';

import '../../config/api_config.dart';
import '../../components/media_picker.dart';
import '../../components/media_preview_carousel.dart';
import '../../models/selected_media.dart';
import '../../models/post.dart';
import '../../services/media_service.dart';
import '../../services/post_service.dart';
import '../../services/api_service.dart';
import '../../models/user_search.dart';
import '../../components/tag_people_dialog.dart';
import '../../components/natural_image.dart';
import '../../state/app_state_manager.dart';
import '../../responsive/desktop_content_wrapper.dart';
import '../chats/chat_image_editor.dart';
import 'package:social_chat_app/src/theme/colors.dart';
import '../../utils/net_image.dart';
import '../../utils/friendly_error.dart';

class CreatePostScreen extends ConsumerStatefulWidget {
  final int? editingPostId;
  final String? initialContent;
  final List<String>? initialImageUrls; // Add this to pass existing media URLs
  final PostVisibility? initialVisibility; // Add this to preserve visibility when editing
  const CreatePostScreen({
    super.key, 
    this.editingPostId, 
    this.initialContent,
    this.initialImageUrls,
    this.initialVisibility,
  });

  @override
  ConsumerState<CreatePostScreen> createState() => _CreatePostScreenState();
}

class _CreatePostScreenState extends ConsumerState<CreatePostScreen>
    with SingleTickerProviderStateMixin {
  final _controller = TextEditingController();
  final _mediaPicker = MediaPicker();
  final List<SelectedMedia> _selected = [];
  bool _uploading = false;
  double _progress = 0.0;
  List<UserSearch> _taggedUsers = [];

  // @mention autocomplete: active only while the caret sits inside an
  // unfinished "@token" (no whitespace since the @). Results come from the
  // same search endpoint used by the Tag People dialog.
  List<Map<String, dynamic>> _mentionResults = [];
  bool _mentionSearching = false;
  int? _mentionStart;
  Timer? _mentionDebounce;

  // Close Friends feature - visibility state
  PostVisibility _selectedVisibility = PostVisibility.PUBLIC;
  
  // Track existing media URLs (for editing)
  List<String> _existingMediaUrls = [];
  
  // User profile data
  String _fullName = '';
  String? _profilePicUrl;

  void _onContentChanged() {
    if (mounted) setState(() {});
    _detectMentionQuery();
  }

  /// Looks backward from the caret for an unfinished "@token" (an @ not
  /// preceded by a word character, with no whitespace between it and the
  /// caret) and kicks off a debounced user search for it. Clears the
  /// dropdown as soon as that condition no longer holds.
  void _detectMentionQuery() {
    final text = _controller.text;
    final caret = _controller.selection.baseOffset;
    if (caret < 0 || caret > text.length) {
      _clearMentionState();
      return;
    }

    int at = -1;
    for (int i = caret - 1; i >= 0; i--) {
      final ch = text[i];
      if (ch == '@') {
        final before = i == 0 ? '' : text[i - 1];
        if (!RegExp(r'[A-Za-z0-9_]').hasMatch(before)) {
          at = i;
        }
        break;
      }
      if (RegExp(r'\s').hasMatch(ch)) break;
    }

    if (at == -1) {
      _clearMentionState();
      return;
    }

    final query = text.substring(at + 1, caret);
    if (query.contains(RegExp(r'\s'))) {
      _clearMentionState();
      return;
    }

    _mentionStart = at;
    _mentionDebounce?.cancel();
    _mentionDebounce = Timer(const Duration(milliseconds: 250), () => _searchMentions(query));
  }

  void _clearMentionState() {
    _mentionDebounce?.cancel();
    if (_mentionStart != null || _mentionResults.isNotEmpty) {
      setState(() {
        _mentionStart = null;
        _mentionResults = [];
        _mentionSearching = false;
      });
    }
  }

  Future<void> _searchMentions(String query) async {
    if (!mounted || _mentionStart == null) return;
    setState(() => _mentionSearching = true);
    try {
      final results = query.isEmpty
          ? await ApiService.getSuggestedUsers(size: 8)
          : await ApiService.searchUsers(query, size: 8);
      final currentUserId = await ApiService.getUserId();
      if (!mounted || _mentionStart == null) return;
      setState(() {
        _mentionResults = results.where((u) => u['userId'] != currentUserId).toList();
        _mentionSearching = false;
      });
    } catch (_) {
      if (mounted) setState(() => _mentionSearching = false);
    }
  }

  void _insertMention(Map<String, dynamic> user) {
    final start = _mentionStart;
    if (start == null) return;
    final username = user['username']?.toString() ?? '';
    final caret = _controller.selection.baseOffset;
    final text = _controller.text;
    final safeCaret = caret >= 0 && caret <= text.length ? caret : text.length;
    final newText = text.replaceRange(start, safeCaret, '@$username ');
    _controller.value = TextEditingValue(
      text: newText,
      selection: TextSelection.collapsed(offset: start + username.length + 2),
    );
    _clearMentionState();
  }

  @override
  void dispose() {
    _mentionDebounce?.cancel();
    _controller.removeListener(_onContentChanged);
    _controller.dispose();
    super.dispose();
  }

  @override
  void initState() {
    super.initState();
    // Rebuild as the user types so the Post button enables/disables on text
    // alone (needed now that text-only posts are allowed). Also keeps the
    // character counter in sync.
    _controller.addListener(_onContentChanged);
    if (widget.initialContent != null) {
      _controller.text = widget.initialContent!;
    }
    // Load existing media URLs for editing
    if (widget.initialImageUrls != null) {
      _existingMediaUrls = List.from(widget.initialImageUrls!);
    }
    // Load existing visibility for editing (CRITICAL FIX)
    if (widget.initialVisibility != null) {
      _selectedVisibility = widget.initialVisibility!;
    }
    _loadUserProfile();
  }
  
  Future<void> _loadUserProfile() async {
    try {
      final profile = await ApiService.getMyProfile();
      if (mounted) {
        setState(() {
          _fullName = profile['fullName'] ?? '';
          _profilePicUrl = profile['profilePictureUrl'];
        });
      }
    } catch (e) {
      print('Error loading profile: $e');
    }
  }
  
  String _getInitials(String name) {
    final trimmed = name.trim();
    if (trimmed.isEmpty) return '?';
    final parts = trimmed.split(' ');
    if (parts.length >= 2) {
      return '${parts[0][0]}${parts[1][0]}'.toUpperCase();
    }
    return parts[0][0].toUpperCase();
  }

  /// The "how it'll look in the post" preview + Crop button — shown only
  /// on demand, in a bottom sheet opened from a thumbnail's own edit icon
  /// (see MediaPreviewCarousel's onEdit), not automatically for every pick.
  Future<void> _showPreviewSheet(SelectedMedia m) async {
    await showModalBottomSheet(
      context: context,
      isScrollControlled: true,
      backgroundColor: Colors.transparent,
      builder: (sheetContext) => StatefulBuilder(
        builder: (sheetContext, setSheetState) => DraggableScrollableSheet(
          initialChildSize: 0.75,
          minChildSize: 0.4,
          maxChildSize: 0.95,
          expand: false,
          builder: (context, scrollController) => Container(
            decoration: BoxDecoration(
              color: Theme.of(context).scaffoldBackgroundColor,
              borderRadius: const BorderRadius.vertical(top: Radius.circular(24)),
            ),
            child: SingleChildScrollView(
              controller: scrollController,
              padding: const EdgeInsets.all(16),
              child: _buildPreviewContent(
                Theme.of(context),
                m,
                // Re-render this sheet in place after a crop lands, so the
                // preview updates without needing to close and reopen it.
                onCropped: () => setSheetState(() {}),
              ),
            ),
          ),
        ),
      ),
    );
  }

  Widget _buildPreviewContent(ThemeData theme, SelectedMedia m, {VoidCallback? onCropped}) {
    if (m.type == MediaType.video) {
      return GestureDetector(
        onTap: () => showDialog(context: context, builder: (_) => VideoPreviewDialog(file: m.file)),
        child: Container(
          height: 220,
          decoration: BoxDecoration(borderRadius: BorderRadius.circular(16), color: AppColors.surface2),
          alignment: Alignment.center,
          child: const Icon(Icons.play_circle_fill, size: 56, color: Colors.white70),
        ),
      );
    }

    return FutureBuilder<Uint8List>(
      // Keying on croppedBytes (via the future's identity is fine since
      // FutureBuilder reruns when the *future itself* changes, and
      // onCropped forces this whole subtree to rebuild) picks up a fresh
      // crop immediately.
      future: loadSelectedMediaBytes(m),
      builder: (context, snapshot) {
        if (!snapshot.hasData) {
          return Container(
            height: 220,
            decoration: BoxDecoration(borderRadius: BorderRadius.circular(16), color: AppColors.surface2),
            alignment: Alignment.center,
            child: const CircularProgressIndicator(),
          );
        }
        return Column(
          crossAxisAlignment: CrossAxisAlignment.end,
          mainAxisSize: MainAxisSize.min,
          children: [
            NaturalImage(
              // Bytes identity changes on crop, so the widget correctly
              // re-resolves and re-measures instead of showing a stale frame.
              provider: MemoryImage(snapshot.data!),
              maxHeight: 420,
              borderRadius: BorderRadius.circular(16),
            ),
            const SizedBox(height: 6),
            TextButton.icon(
              onPressed: () async {
                await _openCropper(m);
                onCropped?.call();
              },
              icon: const Icon(Icons.crop, size: 18),
              label: Text(m.croppedBytes != null ? 'Edit crop' : 'Crop'),
            ),
          ],
        );
      },
    );
  }

  /// Opt-in only — per spec, nothing is ever cropped unless the user
  /// explicitly asks for it here. `ChatImageEditor` is a generic
  /// bytes-in/bytes-out cropper (despite the name — built for chat
  /// attachments originally, nothing chat-specific in it) via the
  /// `crop_your_image` package, reused rather than duplicated.
  Future<void> _openCropper(SelectedMedia m) async {
    final bytes = await loadSelectedMediaBytes(m);
    if (!mounted) return;
    final cropped = await Navigator.of(context).push<Uint8List>(
      MaterialPageRoute(builder: (_) => ChatImageEditor(imageBytes: bytes)),
    );
    if (cropped != null && mounted) {
      setState(() {
        final idx = _selected.indexWhere((e) => e.id == m.id);
        if (idx != -1) _selected[idx] = _selected[idx].copyWith(croppedBytes: cropped);
      });
    }
  }

  /// How many more photos/videos this post can still take before hitting
  /// the cap. Never negative — clamped so a post that's somehow already at
  /// or past the limit (shouldn't happen, but defensive) just reads as 0.
  int get _remainingMediaSlots =>
      (MediaPicker.maxImagesPerPost - _selected.length).clamp(0, MediaPicker.maxImagesPerPost);

  void _showMediaLimitReached() {
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(content: Text('You can add up to ${MediaPicker.maxImagesPerPost} photos/videos per post')),
    );
  }

  void _showTooLarge(String fileName) {
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(content: Text('"$fileName" is over the ${MediaPicker.maxFileSizeLabel} limit and was not added')),
    );
  }

  /// Shared by every "pick multiple images" entry point (the bottom sheet
  /// and the Photo action pill) — passes the *remaining* slot count to the
  /// OS picker itself (so a single picking session can't alone exceed the
  /// cap) and shows a clear message if there's no room left at all.
  Future<void> _pickAndAddImages() async {
    if (_remainingMediaSlots <= 0) {
      _showMediaLimitReached();
      return;
    }
    final result = await _mediaPicker.pickImages(limit: _remainingMediaSlots);
    if (!mounted) return;
    if (result.items.isNotEmpty) setState(() => _selected.addAll(result.items));
    if (result.skippedForSize.isNotEmpty) {
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(result.skippedForSize.length == 1
              ? '"${result.skippedForSize.first}" is over the ${MediaPicker.maxFileSizeLabel} limit and was not added'
              : '${result.skippedForSize.length} files were over the ${MediaPicker.maxFileSizeLabel} limit and were not added'),
        ),
      );
    }
  }

  /// Shared by every "add one item" entry point (pick/take video, take
  /// photo) — same cap, checked before the OS picker even opens.
  Future<void> _addSingleMedia(Future<SelectedMedia?> Function() picker) async {
    if (_remainingMediaSlots <= 0) {
      _showMediaLimitReached();
      return;
    }
    try {
      final item = await picker();
      if (item == null || !mounted) return;
      setState(() => _selected.add(item));
    } on MediaTooLargeException catch (e) {
      if (mounted) _showTooLarge(e.fileName);
    }
  }

  Future<void> _openPickerSheet() async {
    showModalBottomSheet(
      context: context,
      builder: (c) => SafeArea(
        child: Wrap(
          children: [
            ListTile(
              leading: const Icon(Icons.photo_library),
              title: const Text('Pick Photos'),
              onTap: () async {
                Navigator.of(c).pop();
                await _pickAndAddImages();
              },
            ),
            ListTile(
              leading: const Icon(Icons.video_library),
              title: const Text('Pick Video'),
              onTap: () async {
                Navigator.of(c).pop();
                await _addSingleMedia(_mediaPicker.pickVideo);
              },
            ),
            ListTile(
              leading: const Icon(Icons.camera_alt),
              title: const Text('Take Photo'),
              onTap: () async {
                Navigator.of(c).pop();
                await _addSingleMedia(_mediaPicker.takePhoto);
              },
            ),
            ListTile(
              leading: const Icon(Icons.videocam),
              title: const Text('Take Video'),
              onTap: () async {
                Navigator.of(c).pop();
                await _addSingleMedia(_mediaPicker.takeVideo);
              },
            ),
            ListTile(
              leading: const Icon(Icons.close),
              title: const Text('Cancel'),
              onTap: () => Navigator.of(c).pop(),
            ),
          ],
        ),
      ),
    );
  }

  Future<void> _post() async {
    final content = _controller.text.trim();
    
    // A post needs text OR media - text-only posts are allowed.
    // This mirrors the backend rule (PostRequest: hasContent || hasImages).
    final hasMedia = _selected.isNotEmpty || _existingMediaUrls.isNotEmpty;
    if (content.isEmpty && !hasMedia) {
      Fluttertoast.showToast(
          msg: 'Write something or attach a photo or video');
      return;
    }

    setState(() {
      _uploading = true;
      _progress = 0.0;
    });

    // Upload selected media
    final List<String> uploadedUrls = [];
    if (_selected.isNotEmpty) {
      final total = _selected.length;
      var completed = 0;

      for (final m in _selected) {
        try {
          final url = await MediaService.uploadMedia(m, (p) {
            setState(() {
              _progress = (completed + p) / total;
            });
          });
          uploadedUrls.add(url);
          completed++;
        } catch (e) {
          Fluttertoast.showToast(msg: 'Failed to upload media: ${errorText(e)}');
          setState(() {
            _uploading = false;
            _progress = 0.0;
          });
          return;
        }
      }
    }

    var success = false;
    try {
      final actorName = await ApiService.getFullName() ?? 'Someone';
      if (widget.editingPostId != null) {
        // For editing, use newly uploaded media OR keep existing if no new media
        final List<String> finalUrls = uploadedUrls.isNotEmpty 
            ? uploadedUrls  // Use new media (replaces old)
            : _existingMediaUrls; // Keep existing media if no new uploads
        
        await ref.read(postProvider.notifier).editPost(
          widget.editingPostId!,
          content: content,
          imageUrls: finalUrls,
          visibility: _selectedVisibility.name,
        );
      } else {
        final currentUserId = await ApiService.getUserId();
        final filteredTaggedUserIds = _taggedUsers
            .map((u) => u.userId)
            .where((id) => id > 0 && id != (currentUserId ?? -1))
            .toList();
        await ref.read(postProvider.notifier).addPost(
              content: content,
              imageUrls: uploadedUrls,
              taggedUserIds: filteredTaggedUserIds,
              actorName: actorName,
              visibility: _selectedVisibility.name,
            );
      }
      success = true;
      Fluttertoast.showToast(msg: widget.editingPostId != null ? 'Post updated successfully' : 'Posted successfully');
      
      // ✅ Auto-refresh posts to show new post with correct timestamp
      if (mounted) {
        ref.read(postProvider.notifier).refreshPosts();
      }
      
      if (mounted) {
        // If editing, navigate back to previous screen then go to home
        if (widget.editingPostId != null) {
          Navigator.of(context).popUntil((route) => route.isFirst);
          ref.read(appStateProvider.notifier).goToHomeTab();
        } else {
          // For new posts, just close the modal/screen
          if (Navigator.of(context).canPop()) {
            Navigator.of(context).pop();
          } else {
            ref.read(appStateProvider.notifier).closeModal();
          }
        }
      }
    } catch (e) {
      Fluttertoast.showToast(msg: 'Failed to post: ${errorText(e)}');
    } finally {
      if (mounted) {
        setState(() {
          _uploading = false;
          _progress = 0.0;
          if (success) {
            _selected.clear();
            _controller.clear();
          }
        });
      }
    }
  }


  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final primary = theme.colorScheme.primary;
    // Enabled when there is text OR media (same rule for new posts and edits),
    // so text-only posts are possible.
    final hasMedia = _existingMediaUrls.isNotEmpty || _selected.isNotEmpty;
    final hasText = _controller.text.trim().isNotEmpty;
    final canPost = (hasText || hasMedia) && !_uploading;

    void _handleBack() {
      // Check if we can pop (opened via Navigator.push)
      if (Navigator.of(context).canPop()) {
        Navigator.of(context).pop();
      } else {
        // Opened as modal, close the modal
        ref.read(appStateProvider.notifier).closeModal();
      }
    }

    return PopScope(
      canPop: true,
      child: Scaffold(
        appBar: PreferredSize(
          preferredSize: const Size.fromHeight(kToolbarHeight),
          child: SafeArea(
            child: Container(
              color: theme.cardColor,
              padding: const EdgeInsets.symmetric(horizontal: 8),
              child: Row(
                children: [
                  IconButton(
                    tooltip: 'Back',
                    icon: Icon(Icons.arrow_back,
                        color: theme.iconTheme.color ?? Colors.black87),
                    onPressed: _handleBack,
                  ),
                  const SizedBox(width: 8),
                  Expanded(
                    child: Center(
                      child: Text(
                        widget.editingPostId != null ? 'Edit Post' : 'Create Post',
                        style: TextStyle(
                          color: primary, 
                          fontWeight: FontWeight.w700
                        )
                      ),
                    ),
                  ),
                  Padding(
                    padding: const EdgeInsets.all(8.0),
                    child: ElevatedButton(
                      onPressed: canPost && !_uploading ? _post : null,
                      style: ElevatedButton.styleFrom(
                        backgroundColor: primary,
                        foregroundColor: Colors.white,
                        shape: RoundedRectangleBorder(
                            borderRadius: BorderRadius.circular(24)),
                        padding: const EdgeInsets.symmetric(
                            horizontal: 18, vertical: 10),
                      ),
                      child: _uploading
                          ? SizedBox(
                              width: 100,
                              child: LinearProgressIndicator(
                                  value: _progress,
                                  color: Colors.white,
                                  backgroundColor:
                                      primary.withAlpha((0.3 * 255).round())),
                            )
                          : const Text('Post'),
                    ),
                  ),
                ],
              ),
            ),
          ),
        ),
        body: SafeArea(
          child: DesktopContentWrapper(
          maxWidth: 640,
          child: SingleChildScrollView(
            padding: const EdgeInsets.all(16),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Row(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    // Avatar with profile picture
                    _profilePicUrl != null && _profilePicUrl!.isNotEmpty
                        ? CircleAvatar(
                            radius: 22,
                            backgroundImage: netImage(
                              _profilePicUrl!.startsWith('http')
                                  ? _profilePicUrl!
                                  : '${ApiConfig.serverUrl}/api/social$_profilePicUrl', w: kImageSmall),
                          )
                        : CircleAvatar(
                            radius: 22,
                            backgroundColor: primary,
                            child: Text(
                              _getInitials(_fullName),
                              style: TextStyle(
                                color: theme.textTheme.bodyLarge?.color ??
                                    Colors.white),
                            )),
                    const SizedBox(width: 12),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          TextField(
                            controller: _controller,
                            maxLines: null,
                            minLines: 5,
                            decoration: InputDecoration(
                              hintText: "What's on your mind?",
                              border: InputBorder.none,
                            ),
                          ),
                          Row(
                            mainAxisAlignment: MainAxisAlignment.spaceBetween,
                            children: [
                              Wrap(
                                spacing: 8,
                                children: _taggedUsers
                                    .map((u) => Chip(label: Text(u.fullName)))
                                    .toList(),
                              ),
                              Text('${_controller.text.length}/280',
                                  style: TextStyle(
                                      color: theme.textTheme.bodySmall?.color,
                                      fontSize: 12)),
                            ],
                          )
                        ],
                      ),
                    )
                  ],
                ),
                if (_mentionStart != null) _buildMentionSuggestions(theme),
                const SizedBox(height: 12),

                // Display existing media when editing
                if (widget.editingPostId != null && _existingMediaUrls.isNotEmpty)
                  Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        'Current Media',
                        style: TextStyle(
                          fontWeight: FontWeight.w600,
                          color: theme.textTheme.bodyLarge?.color,
                        ),
                      ),
                      const SizedBox(height: 8),
                      SizedBox(
                        height: 120,
                        child: ListView.builder(
                          scrollDirection: Axis.horizontal,
                          itemCount: _existingMediaUrls.length,
                          itemBuilder: (context, index) {
                            final url = _existingMediaUrls[index];
                            final isVideo = mediaPath(url).endsWith('.mp4') ||
                                mediaPath(url).endsWith('.mov') ||
                                mediaPath(url).endsWith('.webm');
                            
                            return Container(
                              width: 120,
                              margin: const EdgeInsets.only(right: 8),
                              child: Stack(
                                children: [
                                  Container(
                                    decoration: BoxDecoration(
                                      borderRadius: BorderRadius.circular(8),
                                      border: Border.all(color: AppColors.border),
                                    ),
                                    child: ClipRRect(
                                      borderRadius: BorderRadius.circular(8),
                                      child: isVideo
                                          ? Container(
                                              color: Colors.black,
                                              child: const Center(
                                                child: Icon(
                                                  Icons.play_circle_filled,
                                                  color: Colors.white,
                                                  size: 40,
                                                ),
                                              ),
                                            )
                                          : Image(image: netImage(url, w: kImageMedium),
                                              fit: BoxFit.cover,
                                              errorBuilder: (context, error, stackTrace) {
                                                return Container(
                                                  color: AppColors.surface2,
                                                  child: const Center(
                                                    child: Icon(Icons.broken_image),
                                                  ),
                                                );
                                              },
                                            ),
                                    ),
                                  ),
                                  // Delete button
                                  Positioned(
                                    top: 4,
                                    right: 4,
                                    child: GestureDetector(
                                      onTap: () {
                                        setState(() {
                                          _existingMediaUrls.removeAt(index);
                                        });
                                      },
                                      child: Container(
                                        padding: const EdgeInsets.all(4),
                                        decoration: BoxDecoration(
                                          color: AppColors.danger,
                                          shape: BoxShape.circle,
                                        ),
                                        child: const Icon(
                                          Icons.close,
                                          color: Colors.white,
                                          size: 16,
                                        ),
                                      ),
                                    ),
                                  ),
                                ],
                              ),
                            );
                          },
                        ),
                      ),
                      const SizedBox(height: 12),
                    ],
                  ),

                // Media area
                if (widget.editingPostId != null && _existingMediaUrls.isNotEmpty)
                  Padding(
                    padding: const EdgeInsets.only(bottom: 8),
                    child: Text(
                      'Upload New Media (Replaces Current)',
                      style: TextStyle(
                        fontWeight: FontWeight.w600,
                        color: theme.textTheme.bodyLarge?.color,
                      ),
                    ),
                  ),
                if (_selected.isEmpty)
                  GestureDetector(
                    onTap: _openPickerSheet,
                    child: DottedBox(
                      child: SizedBox(
                        height: 140,
                        child: Center(
                          child: Column(
                            mainAxisSize: MainAxisSize.min,
                            children: [
                              Icon(Icons.cloud_upload,
                                  size: 36,
                                  color: theme.iconTheme.color?.withValues(alpha: 0.5)),
                              const SizedBox(height: 8),
                              Text('Add photos or videos',
                                  style: TextStyle(
                                      color: theme.textTheme.bodyMedium?.color)),
                              const SizedBox(height: 4),
                              Text(
                                'Up to ${MediaPicker.maxImagesPerPost} files, ${MediaPicker.maxFileSizeLabel} each',
                                style: TextStyle(
                                    fontSize: 11.5,
                                    color: AppColors.mutedSolid),
                              ),
                            ],
                          ),
                        ),
                      ),
                    ),
                  )
                else
                  // Thumbnails only, by default — the full "how it'll look
                  // in the post" preview + Crop button live behind each
                  // thumbnail's own edit icon (see MediaPreviewCarousel's
                  // onEdit), not shown automatically for every pick.
                  Padding(
                    padding: const EdgeInsets.symmetric(horizontal: 4),
                    child: Text(
                      '${_selected.length} ${_selected.length == 1 ? 'item' : 'items'} selected — tap ✎ on one to preview or crop',
                      style: TextStyle(color: AppColors.mutedSolid, fontSize: 12.5),
                    ),
                  ),

                const SizedBox(height: 12),

                MediaPreviewCarousel(
                  items: _selected,
                  onRemove: (m) {
                    setState(() => _selected.removeWhere((e) => e.id == m.id));
                  },
                  onTap: (m) {
                    if (m.type == MediaType.video) {
                      showDialog(
                          context: context,
                          builder: (_) => VideoPreviewDialog(file: m.file));
                    }
                    // Images: no action on a plain tap — preview/crop lives
                    // behind the explicit edit icon below (onEdit), not the
                    // thumbnail itself.
                  },
                  onEdit: (m) => _showPreviewSheet(m),
                ),

                const SizedBox(height: 18),

                // action chips
                Row(
                  children: [
                    ActionPill(
                        label: 'Photo',
                        color: AppColors.accentSubtle100,
                        onTap: _pickAndAddImages),
                    const SizedBox(width: 8),
                    ActionPill(
                        label: 'Video',
                        color: AppColors.accentSubtle100,
                        onTap: () => _addSingleMedia(_mediaPicker.pickVideo)),
                    const SizedBox(width: 8),
                    ActionPill(
                        label: 'Tag',
                        color: AppColors.goldSubtle100,
                        onTap: _openTagDialog),
                  ],
                ),

                const SizedBox(height: 12),

                // Visibility selector (Close Friends feature)
                Container(
                  padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
                  decoration: BoxDecoration(
                    border: Border.all(color: AppColors.border),
                    borderRadius: BorderRadius.circular(8),
                  ),
                  child: Row(
                    children: [
                      Icon(Icons.public, size: 20, color: AppColors.mutedSolid),
                      const SizedBox(width: 12),
                      const Text(
                        'Visibility:',
                        style: TextStyle(
                          fontSize: 14,
                          fontWeight: FontWeight.w500,
                        ),
                      ),
                      const SizedBox(width: 12),
                      Expanded(
                        child: DropdownButtonHideUnderline(
                          child: DropdownButton<PostVisibility>(
                            value: _selectedVisibility,
                            isExpanded: true,
                            items: [
                              DropdownMenuItem(
                                value: PostVisibility.PUBLIC,
                                child: Row(
                                  children: [
                                    Icon(Icons.public, size: 18, color: primary),
                                    const SizedBox(width: 8),
                                    const Text('Public'),
                                  ],
                                ),
                              ),
                              DropdownMenuItem(
                                value: PostVisibility.CLOSE_FRIENDS,
                                child: Row(
                                  children: [
                                    Icon(Icons.star, size: 18, color: AppColors.primary),
                                    const SizedBox(width: 8),
                                    Text(
                                      'Close Friends',
                                      style: TextStyle(color: AppColors.primary),
                                    ),
                                  ],
                                ),
                              ),
                            ],
                            onChanged: (value) {
                              if (value != null) {
                                setState(() {
                                  _selectedVisibility = value;
                                });
                              }
                            },
                          ),
                        ),
                      ),
                    ],
                  ),
                ),

                const SizedBox(height: 40),
              ],
            ),
          ),
          ),
        ),
      ),
    );
  }

  Widget _buildMentionSuggestions(ThemeData theme) {
    return Container(
      margin: const EdgeInsets.only(top: 4, bottom: 4),
      constraints: const BoxConstraints(maxHeight: 220),
      decoration: BoxDecoration(
        color: theme.cardColor,
        borderRadius: BorderRadius.circular(12),
        border: Border.all(color: AppColors.border),
      ),
      child: _mentionSearching
          ? const Padding(
              padding: EdgeInsets.all(16),
              child: Center(
                  child: SizedBox(
                      width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2))),
            )
          : _mentionResults.isEmpty
              ? Padding(
                  padding: const EdgeInsets.all(16),
                  child: Text('No matching users',
                      style: TextStyle(color: AppColors.mutedSolid, fontSize: 13)),
                )
              : ListView.builder(
                  shrinkWrap: true,
                  padding: EdgeInsets.zero,
                  itemCount: _mentionResults.length,
                  itemBuilder: (context, index) {
                    final u = _mentionResults[index];
                    final pic = u['profilePictureUrl']?.toString();
                    final hasPic = pic != null && pic.isNotEmpty;
                    return ListTile(
                      dense: true,
                      leading: CircleAvatar(
                        radius: 18,
                        backgroundColor: theme.colorScheme.primary,
                        backgroundImage: hasPic
                            ? netImage(
                                pic.startsWith('http') ? pic : '${ApiConfig.serverUrl}/api/social$pic', w: kImageSmall)
                            : null,
                        child: hasPic
                            ? null
                            : Text(
                                _getInitials(u['fullName']?.toString() ?? u['username']?.toString() ?? '?'),
                                style: const TextStyle(color: Colors.white, fontSize: 13),
                              ),
                      ),
                      title: Text(u['fullName']?.toString().isNotEmpty == true
                          ? u['fullName'].toString()
                          : '@${u['username']}'),
                      subtitle: Text('@${u['username']}'),
                      onTap: () => _insertMention(u),
                    );
                  },
                ),
    );
  }

  Future<void> _openTagDialog() async {
    final sel = await showDialog<List<UserSearch>>(
      context: context,
      builder: (c) => TagPeopleDialog(initiallyTagged: _taggedUsers),
    );
    if (sel != null) setState(() => _taggedUsers = sel);
  }
}

class DottedBox extends StatelessWidget {
  final Widget child;
  const DottedBox({super.key, required this.child});
  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Container(
      decoration: BoxDecoration(
          borderRadius: BorderRadius.circular(12),
          border: Border.all(
              color: theme.dividerColor, width: 1.5, style: BorderStyle.solid)),
      child: child,
    );
  }
}

class ActionPill extends StatelessWidget {
  final String label;
  final Color color;
  final VoidCallback onTap;
  const ActionPill(
      {super.key,
      required this.label,
      required this.color,
      required this.onTap});
  @override
  Widget build(BuildContext context) {
    final luminance = color.computeLuminance();
    final textColor = luminance > 0.6 ? Colors.black : Colors.white;
    return GestureDetector(
      onTap: onTap,
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 8),
        decoration: BoxDecoration(
            color: color, borderRadius: BorderRadius.circular(12)),
        child: Text(label,
            style: TextStyle(color: textColor, fontWeight: FontWeight.w600)),
      ),
    );
  }
}

class VideoPreviewDialog extends StatefulWidget {
  final File file;
  const VideoPreviewDialog({super.key, required this.file});
  @override
  State<VideoPreviewDialog> createState() => _VideoPreviewDialogState();
}

class _VideoPreviewDialogState extends State<VideoPreviewDialog> {
  late VideoPlayerController _ctl;
  @override
  void initState() {
    super.initState();
    _ctl = VideoPlayerController.file(widget.file)
      ..initialize().then((_) {
        setState(() {});
        _ctl.play();
      });
  }

  @override
  void dispose() {
    _ctl.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return Dialog(
      child: AspectRatio(
        aspectRatio: _ctl.value.aspectRatio,
        child: VideoPlayer(_ctl),
      ),
    );
  }
}
