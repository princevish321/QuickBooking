package com.quickbooking.app.ui.slots

import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.view.SurfaceControlViewHost

/**
 * Cross-process surface IPC between :slot1..:slot4 processes and the main
 * process (MultiSlotGridActivity). Hand-written Binder interface (instead
 * of .aidl): the AIDL compiler in this toolchain rejects the nested
 * `SurfaceControlViewHost.SurfacePackage` parcelable type, and a manual
 * Stub/Proxy is fully deterministic across API 30+..37.
 *
 * [SurfaceControlViewHost.SurfacePackage] is Parcelable and crosses the
 * Binder boundary via its CREATOR on the reply parcel.
 */
interface ISlotSurfaceService {

    fun getSurfacePackage(slot: Int): SurfaceControlViewHost.SurfacePackage?

    fun setSurfaceBound(slot: Int, bound: Boolean)

    fun setSurfaceSize(slot: Int, widthPx: Int, heightPx: Int)

    fun forwardTouchEvent(slot: Int, x: Float, y: Float, action: Int)

    /** Multi-pointer touch (pinch zoom): normalized 0..1 coords per pointer.
     *  [actionIndex] is the pointer index for ACTION_POINTER_DOWN/UP (the
     *  masked action alone loses which finger lifted — master audit R3). */
    fun forwardTouchMulti(
        slot: Int, action: Int, actionIndex: Int, downTimeMs: Long, eventTimeMs: Long,
        xs: FloatArray, ys: FloatArray, ids: IntArray
    )

    /** Grid zoom pills: direction +1 in, -1 out, 0 fit/auto-fit reset. */
    fun zoomCommand(slot: Int, direction: Int)

    /** Monotonic host generation for [slot]: changes only on attach/detach,
     *  letting the client dedup polls without re-binding the surface. */
    fun getSurfaceGeneration(slot: Int): Long

    /** Packed host buffer size (width<<32 | height) for [slot], 0 if none. */
    fun getSurfaceSize(slot: Int): Long


    companion object {
        const val DESCRIPTOR = "com.quickbooking.app.ui.slots.ISlotSurfaceService"
        const val TRANSACTION_GET_SURFACE_PACKAGE = IBinder.FIRST_CALL_TRANSACTION
        const val TRANSACTION_SET_SURFACE_BOUND = IBinder.FIRST_CALL_TRANSACTION + 1
        const val TRANSACTION_SET_SURFACE_SIZE = IBinder.FIRST_CALL_TRANSACTION + 2
        const val TRANSACTION_FORWARD_TOUCH = IBinder.FIRST_CALL_TRANSACTION + 3
        const val TRANSACTION_GET_GENERATION = IBinder.FIRST_CALL_TRANSACTION + 4
        const val TRANSACTION_GET_SIZE = IBinder.FIRST_CALL_TRANSACTION + 5
        const val TRANSACTION_FORWARD_TOUCH_MULTI = IBinder.FIRST_CALL_TRANSACTION + 6
        const val TRANSACTION_ZOOM_COMMAND = IBinder.FIRST_CALL_TRANSACTION + 7
    }
}

/** Binder-side base: subclass in the slot service implements the interface
 *  methods and [onTransact] unmarshalling via [dispatchTransact]. */
abstract class SlotSurfaceStub : Binder(), ISlotSurfaceService {

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        if (reply == null) return false
        return when (code) {
            ISlotSurfaceService.TRANSACTION_GET_SURFACE_PACKAGE -> {
                data.enforceInterface(ISlotSurfaceService.DESCRIPTOR)
                val slot = data.readInt()
                val pkg = getSurfacePackage(slot)
                reply.writeNoException()
                if (pkg != null) {
                    reply.writeInt(1)
                    pkg.writeToParcel(reply, android.os.Parcelable.PARCELABLE_WRITE_RETURN_VALUE)
                } else {
                    reply.writeInt(0)
                }
                true
            }
            ISlotSurfaceService.TRANSACTION_SET_SURFACE_BOUND -> {
                data.enforceInterface(ISlotSurfaceService.DESCRIPTOR)
                setSurfaceBound(data.readInt(), data.readInt() != 0)
                reply.writeNoException()
                true
            }
            ISlotSurfaceService.TRANSACTION_SET_SURFACE_SIZE -> {
                data.enforceInterface(ISlotSurfaceService.DESCRIPTOR)
                setSurfaceSize(data.readInt(), data.readInt(), data.readInt())
                reply.writeNoException()
                true
            }
            ISlotSurfaceService.TRANSACTION_FORWARD_TOUCH -> {
                data.enforceInterface(ISlotSurfaceService.DESCRIPTOR)
                forwardTouchEvent(data.readInt(), data.readFloat(), data.readFloat(), data.readInt())
                reply.writeNoException()
                true
            }
            ISlotSurfaceService.TRANSACTION_GET_GENERATION -> {
                data.enforceInterface(ISlotSurfaceService.DESCRIPTOR)
                val gen = getSurfaceGeneration(data.readInt())
                reply.writeNoException()
                reply.writeLong(gen)
                true
            }
            ISlotSurfaceService.TRANSACTION_GET_SIZE -> {
                data.enforceInterface(ISlotSurfaceService.DESCRIPTOR)
                reply.writeNoException()
                reply.writeLong(getSurfaceSize(data.readInt()))
                true
            }
            ISlotSurfaceService.TRANSACTION_FORWARD_TOUCH_MULTI -> {
                data.enforceInterface(ISlotSurfaceService.DESCRIPTOR)
                val slot = data.readInt()
                val action = data.readInt()
                val actionIndex = data.readInt()
                val down = data.readLong()
                val evt = data.readLong()
                val n = data.readInt().coerceIn(0, 16)
                val xs = FloatArray(n).also { data.readFloatArray(it) }
                val ys = FloatArray(n).also { data.readFloatArray(it) }
                val ids = IntArray(n).also { data.readIntArray(it) }
                forwardTouchMulti(slot, action, actionIndex, down, evt, xs, ys, ids)
                reply.writeNoException()
                true
            }
            ISlotSurfaceService.TRANSACTION_ZOOM_COMMAND -> {
                data.enforceInterface(ISlotSurfaceService.DESCRIPTOR)
                zoomCommand(data.readInt(), data.readInt())
                reply.writeNoException()
                true
            }
            else -> super.onTransact(code, data, reply, flags)
        }
    }
}

/** Main-process proxy: marshals each call over Binder to the slot service. */
class SlotSurfaceProxy(private val remote: IBinder) : ISlotSurfaceService {

    override fun getSurfacePackage(slot: Int): SurfaceControlViewHost.SurfacePackage? {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(ISlotSurfaceService.DESCRIPTOR)
            data.writeInt(slot)
            remote.transact(ISlotSurfaceService.TRANSACTION_GET_SURFACE_PACKAGE, data, reply, 0)
            reply.readException()
            if (reply.readInt() != 1) return null
            return SurfaceControlViewHost.SurfacePackage.CREATOR.createFromParcel(reply)
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    override fun setSurfaceBound(slot: Int, bound: Boolean) {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(ISlotSurfaceService.DESCRIPTOR)
            data.writeInt(slot)
            data.writeInt(if (bound) 1 else 0)
            remote.transact(ISlotSurfaceService.TRANSACTION_SET_SURFACE_BOUND, data, reply, 0)
            reply.readException()
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    override fun setSurfaceSize(slot: Int, widthPx: Int, heightPx: Int) {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(ISlotSurfaceService.DESCRIPTOR)
            data.writeInt(slot)
            data.writeInt(widthPx)
            data.writeInt(heightPx)
            remote.transact(ISlotSurfaceService.TRANSACTION_SET_SURFACE_SIZE, data, reply, 0)
            reply.readException()
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    override fun getSurfaceGeneration(slot: Int): Long {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(ISlotSurfaceService.DESCRIPTOR)
            data.writeInt(slot)
            remote.transact(ISlotSurfaceService.TRANSACTION_GET_GENERATION, data, reply, 0)
            reply.readException()
            return reply.readLong()
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    override fun getSurfaceSize(slot: Int): Long {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(ISlotSurfaceService.DESCRIPTOR)
            data.writeInt(slot)
            remote.transact(ISlotSurfaceService.TRANSACTION_GET_SIZE, data, reply, 0)
            reply.readException()
            return reply.readLong()
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    override fun forwardTouchEvent(slot: Int, x: Float, y: Float, action: Int) {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(ISlotSurfaceService.DESCRIPTOR)
            data.writeInt(slot)
            data.writeFloat(x)
            data.writeFloat(y)
            data.writeInt(action)
            remote.transact(ISlotSurfaceService.TRANSACTION_FORWARD_TOUCH, data, reply, 0)
            reply.readException()
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    override fun forwardTouchMulti(
        slot: Int, action: Int, actionIndex: Int, downTimeMs: Long, eventTimeMs: Long,
        xs: FloatArray, ys: FloatArray, ids: IntArray
    ) {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(ISlotSurfaceService.DESCRIPTOR)
            data.writeInt(slot)
            data.writeInt(action)
            data.writeInt(actionIndex)
            data.writeLong(downTimeMs)
            data.writeLong(eventTimeMs)
            data.writeInt(ids.size)
            data.writeFloatArray(xs)
            data.writeFloatArray(ys)
            data.writeIntArray(ids)
            remote.transact(
                ISlotSurfaceService.TRANSACTION_FORWARD_TOUCH_MULTI, data, reply, 0
            )
            reply.readException()
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    override fun zoomCommand(slot: Int, direction: Int) {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(ISlotSurfaceService.DESCRIPTOR)
            data.writeInt(slot)
            data.writeInt(direction)
            remote.transact(ISlotSurfaceService.TRANSACTION_ZOOM_COMMAND, data, reply, 0)
            reply.readException()
        } finally {
            reply.recycle()
            data.recycle()
        }
    }
}

/** Binder -> interface conversion (mirrors generated AIDL Stub.asInterface). */
object SlotSurfaceInterface {
    fun asInterface(binder: IBinder): ISlotSurfaceService =
        if (binder is ISlotSurfaceService) binder else SlotSurfaceProxy(binder)
}
