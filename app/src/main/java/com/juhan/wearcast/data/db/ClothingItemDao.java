package com.juhan.wearcast.data.db;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

/**
 * 옷 표(clothing_item)를 읽고 쓰는 방법 모음.
 * @Dao 인터페이스에 메서드 모양만 적으면 Room이 빌드할 때 실제 코드를 만들어 준다.
 *
 * - LiveData를 돌려주는 메서드: Room이 알아서 백그라운드에서 읽고, 표가 바뀌면 새 값을 다시 보내 준다.
 * - 그 밖의 메서드: 메인 스레드에서 부르면 앱이 멈추므로 반드시 ExecutorService(백그라운드)에서 부른다.
 */
@Dao
public interface ClothingItemDao {

    @Insert
    long insert(ClothingItem item);

    @Insert
    void insertAll(List<ClothingItem> items);

    @Query("DELETE FROM clothing_item")
    void deleteAll();

    @Update
    void update(ClothingItem item);

    /** 여러 벌을 한 번에 수정 (세탁 바구니의 "세탁하기") */
    @Update
    void updateAll(List<ClothingItem> items);

    @Delete
    void delete(ClothingItem item);

    @Delete
    void deleteItems(List<ClothingItem> items);

    @Query("SELECT * FROM clothing_item WHERE id = :id")
    LiveData<ClothingItem> observeById(long id);

    @Query("SELECT * FROM clothing_item ORDER BY id")
    LiveData<List<ClothingItem>> observeAll();

    @Query("SELECT * FROM clothing_item WHERE category = :category ORDER BY subType, color, material, id")
    LiveData<List<ClothingItem>> observeByCategory(String category);

    @Query("SELECT * FROM clothing_item ORDER BY id")
    List<ClothingItem> getAll();

    @Query("SELECT * FROM clothing_item WHERE id = :id")
    ClothingItem getById(long id);

    @Query("SELECT COUNT(*) FROM clothing_item")
    int count();
}
