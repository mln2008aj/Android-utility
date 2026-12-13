package com.commandcentre.app.system

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.Build
import androidx.core.content.ContextCompat
import com.commandcentre.app.Actions
import com.commandcentre.app.data.PlaceTrigger
import com.commandcentre.app.data.Store
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource

/** Arrive/leave triggers for saved places, using Google Play services geofencing. */
object GeoFences {
    fun hasFine(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun hasBackground(ctx: Context) = Build.VERSION.SDK_INT < 29 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun pendingIntent(ctx: Context): PendingIntent {
        val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        else PendingIntent.FLAG_UPDATE_CURRENT
        return PendingIntent.getBroadcast(
            ctx, 7020, Intent(ctx, GeofenceReceiver::class.java).setAction(Actions.GEOFENCE), flags,
        )
    }

    /** Place ids that some enabled rule or open task is waiting on. */
    fun watchedPlaceIds(): Set<Long> {
        val fromRules = Store.rules.value
            .filter { it.enabled && (it.trigger.type == Triggers.PLACE_ENTER || it.trigger.type == Triggers.PLACE_EXIT) }
            .mapNotNull { it.trigger.placeId }
        val fromTasks = Store.tasks.value
            .filter { !it.done && it.placeTrigger != PlaceTrigger.NONE }
            .mapNotNull { it.placeId }
        return (fromRules + fromTasks).toSet()
    }

    @SuppressLint("MissingPermission")
    fun sync(ctx: Context) {
        try {
            val client = LocationServices.getGeofencingClient(ctx)
            val pi = pendingIntent(ctx)
            val ids = watchedPlaceIds()
            val places = Store.places.value.filter { it.id in ids }
            client.removeGeofences(pi).addOnCompleteListener {
                if (places.isEmpty() || !hasFine(ctx) || !hasBackground(ctx)) return@addOnCompleteListener
                val fences = places.map { p ->
                    Geofence.Builder()
                        .setRequestId(p.id.toString())
                        .setCircularRegion(p.lat, p.lng, p.radius.toFloat())
                        .setExpirationDuration(Geofence.NEVER_EXPIRE)
                        .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT)
                        .build()
                }
                val req = GeofencingRequest.Builder().setInitialTrigger(0).addGeofences(fences).build()
                try {
                    client.addGeofences(req, pi)
                } catch (e: SecurityException) {
                    // Permission revoked.
                }
            }
        } catch (e: Exception) {
            // Google Play services missing.
        }
    }

    @SuppressLint("MissingPermission")
    fun currentLocation(ctx: Context, onResult: (Location?) -> Unit) {
        if (!hasFine(ctx)) {
            onResult(null)
            return
        }
        try {
            LocationServices.getFusedLocationProviderClient(ctx)
                .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, CancellationTokenSource().token)
                .addOnSuccessListener { loc -> onResult(loc) }
                .addOnFailureListener { onResult(null) }
        } catch (e: Exception) {
            onResult(null)
        }
    }
}
