package ru.student.caloriepro

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class ServerIntegrationTest {
    private fun fixture(block: (Context) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val names = listOf("remote_session", "remote_cache", "remote_queue")
        val saved = names.associateWith { context.getSharedPreferences(it,Context.MODE_PRIVATE).all.toMap() }
        try { block(context) } finally {
            names.forEach { name ->
                val edit=context.getSharedPreferences(name,Context.MODE_PRIVATE).edit().clear()
                saved.getValue(name).forEach { (key,value) -> edit.putString(key,value as String) }
                check(edit.commit())
            }
        }
    }
    @Test fun serverAccountCrudAndProfileIsolation() = fixture { context ->
        val suffix=java.util.UUID.randomUUID().toString().replace("-", "").take(8)
        val prefix="android_$suffix"
        val a="${prefix}_a";val b="${prefix}_b";val password="StudentPass_123"
        val accounts=AccountStore(context);val api=ServerApi(context);val repository=Repository(context)
        assertTrue(accounts.register(a,password).isNotBlank())
        assertFalse(ProfileStore(context).isAdmin)
        assertTrue(ProfileStore(context).save("Тест Android",75.0,70.0,180.0))
        assertTrue(repository.savePreferences(Preferences(Goal(2300,30,30))))
        assertTrue(repository.add(LocalDate.now(),0,6,150.0))
        val meal=repository.allMeals().single()
        assertTrue(repository.update(meal.id,LocalDate.now(),0,6,200.0))
        assertTrue(accounts.register(b,password).isNotBlank())
        assertEquals(0,repository.allMeals().size)
        assertNull(ProfileStore(context).weight)
        assertEquals(2000,repository.preferences().goal.kcal)
        assertTrue(accounts.login(a,password))
        assertEquals(200.0,repository.allMeals().single().grams,0.0)
        assertEquals(75.0,ProfileStore(context).weight!!,0.0)
        assertEquals(2300,repository.preferences().goal.kcal)
        assertTrue(repository.delete(meal.id));assertTrue(repository.allMeals().isEmpty())
        accounts.logout();assertTrue(api.isGuest)
        android.util.Log.i("CalorieTests", "Created fixtures: $prefix")
    }
    @Test fun guestDiaryUsesJsonWithoutDatabaseConnection() = fixture { context ->
        ServerApi(context).useGuest()
        val repository=Repository(context)
        assertTrue(repository.clear());assertTrue(repository.add(LocalDate.now(),3,7,120.0))
        assertEquals(106.8,repository.total(repository.allMeals()).kcal,0.0001)
    }
    @Test fun durableOfflineChangesSynchronizeWithoutDuplicates() = fixture { context ->
        val prefix="android_"+java.util.UUID.randomUUID().toString().replace("-", "").take(8)
        android.util.Log.i("CalorieTests","Created fixtures: $prefix")
        val account=AccountStore(context)
        account.register(prefix+"_offline","StudentPass_123")
        val offline=Repository(context,ServerApi(context,"http://127.0.0.1:9"))
        assertTrue(offline.add(LocalDate.now(),0,6,150.0))
        val id=offline.allMeals().single().id
        assertTrue(offline.update(id,LocalDate.now(),0,6,200.0))
        assertTrue(offline.updateProfile("Offline",77.0,70.0,180.0))
        assertTrue(offline.savePreferences(Preferences(Goal(2350,30,30))))
        val recreated=Repository(context)
        assertEquals(4,recreated.api.pending.count(recreated.api.owner))
        assertEquals(200.0,recreated.allMeals().single().grams,0.0)
        recreated.sync();assertEquals(0,recreated.api.pending.count(recreated.api.owner))
        recreated.sync();assertEquals(1,recreated.allMeals().size)
        assertEquals(77.0,ProfileStore(context).weight!!,0.0)
        assertEquals(2350,recreated.preferences().goal.kcal)
        assertTrue(offline.delete(id));assertTrue(offline.allMeals().isEmpty())
        recreated.sync();assertTrue(recreated.allMeals().isEmpty())
    }
    @Test fun serverConflictKeepsQueueUntilUserChoosesResolution() = fixture { context ->
        val prefix="android_"+java.util.UUID.randomUUID().toString().replace("-", "").take(8)
        android.util.Log.i("CalorieTests","Created fixtures: $prefix")
        val account=AccountStore(context);account.register(prefix+"_conflict","StudentPass_123")
        val api=ServerApi(context)
        val offline=Repository(context,ServerApi(context,"http://127.0.0.1:9"))
        offline.add(LocalDate.now(),3,7,120.0)
        api.request("PUT","/profile",org.json.JSONObject().put("name","Other device").put("weight",75).put("target",70).put("height",180))
        assertEquals(409,(runCatching {api.sync()}.exceptionOrNull() as ApiException).status)
        assertEquals("conflict",api.pending.status(api.owner));assertEquals(1,api.pending.count(api.owner))
        api.applyLocalChanges();assertEquals(0,api.pending.count(api.owner))
        assertEquals("Other device",ProfileStore(context).displayName)
        assertEquals(1,Repository(context).allMeals().size)
        offline.add(LocalDate.now(),0,6,100.0)
        api.discardPending();assertEquals(1,Repository(context).allMeals().size)
    }
    @Test fun pendingChangesAreIsolatedBetweenAccounts() = fixture { context ->
        val prefix="android_"+java.util.UUID.randomUUID().toString().replace("-", "").take(8)
        android.util.Log.i("CalorieTests","Created fixtures: $prefix")
        val account=AccountStore(context);val api=ServerApi(context)
        account.register(prefix+"_a","StudentPass_123")
        Repository(context,ServerApi(context,"http://127.0.0.1:9")).add(LocalDate.now(),0,6,100.0)
        account.register(prefix+"_b","StudentPass_123")
        assertEquals(0,api.pending.count(api.owner));assertTrue(Repository(context).allMeals().isEmpty())
        account.login(prefix+"_a","StudentPass_123")
        assertEquals(1,api.pending.count(api.owner));api.sync()
        assertEquals(1,Repository(context).allMeals().size)
    }
    @Test fun networkIsRejectedOnMainThread() {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        var rejected=false
        instrumentation.runOnMainSync {
            rejected=runCatching {ServerApi(instrumentation.targetContext).request("GET","/health")}.exceptionOrNull() is IllegalStateException
        }
        assertTrue(rejected)
    }
}
