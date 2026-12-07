import 'package:flutter_test/flutter_test.dart';
import 'package:social_chat_app/src/models/comment.dart';

void main() {
  test('comment like count is read from the server field likesCount', () {
    final c = Comment.fromJson({
      'id': 1, 'postId': 2, 'userId': 3, 'authorName': 'A', 'content': 'hi',
      'createdAt': '2026-12-07T10:00:00', 'likesCount': 4, 'isLikedByCurrentUser': true,
      'replies': [
        {'id': 2, 'postId': 2, 'userId': 4, 'authorName': 'B', 'content': 'yo', 'createdAt': '2026-12-07T10:01:00', 'likesCount': 1},
      ],
    });
    expect(c.likes, 4);
    expect(c.isLikedByCurrentUser, isTrue);
    expect(c.replies.single.likes, 1);
  });
}
