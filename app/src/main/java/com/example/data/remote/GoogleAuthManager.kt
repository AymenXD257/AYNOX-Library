package com.example.data.remote

import android.app.Activity
import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

data class AuthUserInfo(
  val uid: String,
  val displayName: String,
  val email: String?,
  val photoUrl: String?,
)

sealed interface AuthActionResult {
  data class Success(val user: AuthUserInfo) : AuthActionResult
  data object Cancelled : AuthActionResult
  data class Error(val message: String) : AuthActionResult
}

class GoogleAuthManager(
  private val context: Context,
  private val auth: FirebaseAuth,
) {
  private val credentialManager by lazy { CredentialManager.create(context) }

  val authUserFlow: Flow<AuthUserInfo?> = callbackFlow {
    val listener =
      FirebaseAuth.AuthStateListener { firebaseAuth ->
        trySend(firebaseAuth.currentUser?.toAuthUserInfo())
      }
    auth.addAuthStateListener(listener)
    trySend(auth.currentUser?.toAuthUserInfo())
    awaitClose { auth.removeAuthStateListener(listener) }
  }

  fun currentUser(): AuthUserInfo? = auth.currentUser?.toAuthUserInfo()

  private fun resolveWebClientId(): String? {
    val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
    if (resId == 0) return null
    return context.getString(resId).takeIf { it.isNotBlank() }
  }

  suspend fun signInWithGoogle(activity: Activity): AuthActionResult {
    val webClientId =
      resolveWebClientId()
        ?: return AuthActionResult.Error("Google Sign-In client ID is not configured in google-services.json.")

    return try {
      val googleOption = GetSignInWithGoogleOption.Builder(webClientId).build()
      val request = GetCredentialRequest.Builder().addCredentialOption(googleOption).build()
      val response = credentialManager.getCredential(request = request, context = activity)
      handleCredential(response.credential)
    } catch (_: GetCredentialCancellationException) {
      AuthActionResult.Cancelled
    } catch (_: NoCredentialException) {
      // Fall back to GetGoogleIdOption when no saved credential selector matches
      tryGoogleIdSignIn(activity, webClientId)
    } catch (e: GetCredentialException) {
      AuthActionResult.Error(e.errorMessage?.toString() ?: "Google Sign-In failed.")
    } catch (t: Throwable) {
      AuthActionResult.Error(t.localizedMessage ?: "Sign-In failed.")
    }
  }

  private suspend fun tryGoogleIdSignIn(activity: Activity, webClientId: String): AuthActionResult =
    try {
      val idOption =
        GetGoogleIdOption.Builder()
          .setFilterByAuthorizedAccounts(false)
          .setServerClientId(webClientId)
          .setAutoSelectEnabled(false)
          .build()
      val request = GetCredentialRequest.Builder().addCredentialOption(idOption).build()
      val response = credentialManager.getCredential(request = request, context = activity)
      handleCredential(response.credential)
    } catch (_: GetCredentialCancellationException) {
      AuthActionResult.Cancelled
    } catch (_: NoCredentialException) {
      AuthActionResult.Error("No Google account available on this device. Add a Google account in device settings.")
    } catch (t: Throwable) {
      AuthActionResult.Error(t.localizedMessage ?: "Google Sign-In failed.")
    }

  private suspend fun handleCredential(credential: androidx.credentials.Credential): AuthActionResult {
    if (credential is CustomCredential &&
      credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
    ) {
      return try {
        val googleId = GoogleIdTokenCredential.createFrom(credential.data)
        val firebaseCred = GoogleAuthProvider.getCredential(googleId.idToken, null)
        val authResult = auth.signInWithCredential(firebaseCred).await()
        val user =
          authResult.user?.toAuthUserInfo()
            ?: return AuthActionResult.Error("Firebase authentication returned no user.")
        AuthActionResult.Success(user)
      } catch (e: GoogleIdTokenParsingException) {
        AuthActionResult.Error("Invalid Google ID token: ${e.localizedMessage ?: "Parse failure"}")
      } catch (t: Throwable) {
        AuthActionResult.Error(t.localizedMessage ?: "Firebase Google authentication failed.")
      }
    }
    return AuthActionResult.Error("Unexpected credential type received.")
  }

  suspend fun signOut() {
    auth.signOut()
    runCatching {
      credentialManager.clearCredentialState(ClearCredentialStateRequest())
    }
  }
}

fun FirebaseUser.toAuthUserInfo(): AuthUserInfo =
  AuthUserInfo(
    uid = uid,
    displayName = displayName?.takeIf { it.isNotBlank() } ?: email?.substringBefore('@') ?: "AYNOX Reader",
    email = email,
    photoUrl = photoUrl?.toString(),
  )
