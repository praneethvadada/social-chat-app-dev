import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter/material.dart';
import '../models/post.dart';
import '../models/user_profile.dart';
import 'api_service.dart';

class PostNotifier extends StateNotifier<AsyncValue<List<Post>>> {
  PostNotifier() : super(const AsyncValue.data([]));

  static const int _pageSize = 20;
  int _page = 0;
  bool _hasMore = true;
  bool _loadingMore = false;
  bool get hasMore => _hasMore;

  bool get _hasPosts => state.valueOrNull?.isNotEmpty == true;

  /// Shows the feed saved on this device instantly (no spinner), then replaces it with the fresh one.
  /// A spinner only appears when there is nothing saved yet (first launch, new phone).
  Future<void> loadPosts() async {
    if (!_hasPosts) {
      final saved = await ApiService.getCachedFeed();
      if (saved != null && saved.isNotEmpty && !_hasPosts) {
        state = AsyncValue.data(saved);
      } else if (!_hasPosts) {
        state = const AsyncValue.loading();
      }
    }
    try {
      final posts = await ApiService.getPosts(page: 0, size: _pageSize);
      _page = 0;
      _hasMore = posts.length >= _pageSize;
      state = AsyncValue.data(posts);
    } catch (e) {
      // Keep showing what we have when offline; only an empty feed shows the error.
      if (!_hasPosts) state = AsyncValue.error(e, StackTrace.current);
    }
  }

  /// Next page of the feed, appended (called before the user reaches the end).
  Future<void> loadMore() async {
    if (_loadingMore || !_hasMore || !_hasPosts) return;
    _loadingMore = true;
    try {
      final more = await ApiService.getPosts(page: _page + 1, size: _pageSize);
      _page++;
      _hasMore = more.length >= _pageSize;
      final current = state.valueOrNull ?? const <Post>[];
      final have = current.map((p) => p.id).toSet();
      state = AsyncValue.data([...current, ...more.where((p) => !have.contains(p.id))]);
    } catch (_) {
      // Try again on the next scroll.
    } finally {
      _loadingMore = false;
    }
  }

  Future<Post> addPost({
    required String content,
    List<String> imageUrls = const [],
    List<int> taggedUserIds = const [],
    String? actorName,
    String visibility = 'PUBLIC',  // NEW: privacy setting
  }) async {
    final previous = state;
    try {
      final post = await ApiService.createPost(content, imageUrls, visibility: visibility);
      // Send mention notifications for all tagged users in one call
      if (taggedUserIds.isNotEmpty) {
        await ApiService.sendMentionNotification(
          mentionedUserIds: taggedUserIds,
          postId: post.id,
          postContent: content,
        );
      }
      state = state.whenData((posts) => [post, ...posts]);
      return post;
    } catch (e) {
      state = previous;
      rethrow;
    }
  }
  
  Future<Post> addPoll({
    required String question,
    required List<String> options,
    String visibility = 'PUBLIC',
    int? correctOptionIndex,
  }) async {
    final previous = state;
    try {
      final post = await ApiService.createPoll(
        question,
        options,
        visibility: visibility,
        correctOptionIndex: correctOptionIndex,
      );
      state = state.whenData((posts) => [post, ...posts]);
      return post;
    } catch (e) {
      state = previous;
      rethrow;
    }
  }

  Future<Post> addEvent({
    required String title,
    required DateTime startTime,
    String? location,
    String visibility = 'PUBLIC',
  }) async {
    final previous = state;
    try {
      final post = await ApiService.createEvent(title, startTime: startTime, location: location, visibility: visibility);
      state = state.whenData((posts) => [post, ...posts]);
      return post;
    } catch (e) {
      state = previous;
      rethrow;
    }
  }

  Future<void> votePoll(int postId, int optionId) async {
    final previous = state;
    try {
      final updated = await ApiService.votePoll(postId, optionId);
      state = state.whenData((posts) => posts.map((p) => p.id == postId ? updated : p).toList());
    } catch (e) {
      state = previous;
      rethrow;
    }
  }

  Future<void> rsvpEvent(int postId, String status) async {
    final previous = state;
    try {
      final updated = await ApiService.rsvpEvent(postId, status);
      state = state.whenData((posts) => posts.map((p) => p.id == postId ? updated : p).toList());
    } catch (e) {
      state = previous;
      rethrow;
    }
  }

  Future<void> removePost(int postId) async {
    final previous = state;
    try {
      await ApiService.deletePost(postId);
      state = state.whenData((posts) => posts.where((p) => p.id != postId).toList());
    } catch (e) {
      state = previous;
      rethrow;
    }
  }

  Future<Post> editPost(
    int postId, {
    required String content, 
    List<String> imageUrls = const [], 
    String visibility = 'PUBLIC',
  }) async {
    final previous = state;
    try {
      final updated = await ApiService.updatePost(postId, content, imageUrls, visibility: visibility);
      state = state.whenData((posts) => posts.map((p) => p.id == postId ? updated : p).toList());
      return updated;
    } catch (e) {
      state = previous;
      rethrow;
    }
  }
  
  void clearPosts() {
    state = const AsyncValue.data([]);
  }

  Future<void> refreshPosts() => loadPosts();

  /// Update a post's like state without refetching all posts
  void updatePostLikeState({
    required int postId,
    required bool isLiked,
    required int likesCount,
    required List<UserProfile> sampleLikers,
  }) {
    state = state.whenData((posts) {
      return posts.map((post) {
        if (post.id == postId) {
          return post.copyWith(
            isLiked: isLiked,
            likes: likesCount,
            sampleLikers: sampleLikers,
          );
        }
        return post;
      }).toList();
    });
  }
}

final postProvider = StateNotifierProvider<PostNotifier, AsyncValue<List<Post>>>((ref) => PostNotifier());
