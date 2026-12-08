/// Who is signed in on this phone: the token pair Keycloak gave the app. The
/// refresh token is an offline token, good for 30 days unused (BM-40). Kept in
/// the names of Keycloak's token answer, so an answer is stored as it arrives.
class Session {
  const Session({required this.accessToken, required this.refreshToken});

  Session.fromJson(Map<String, dynamic> json)
    : accessToken = json['access_token'] as String,
      refreshToken = json['refresh_token'] as String;

  final String accessToken;
  final String refreshToken;

  Map<String, dynamic> toJson() => {'access_token': accessToken, 'refresh_token': refreshToken};
}
