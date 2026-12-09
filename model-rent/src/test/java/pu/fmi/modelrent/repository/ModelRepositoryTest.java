package pu.fmi.modelrent.repository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pu.fmi.modelrent.model.AiModel;
import pu.fmi.modelrent.model.enums.ModelSize;

import static org.junit.jupiter.api.Assertions.*;

public class ModelRepositoryTest {

    private ModelRepository modelRepository;

    @BeforeEach
    void setUp(){
        modelRepository = new ModelRepository();
    }

    @Test
    void testFoundByNameSuccess(){
        var model = modelRepository.findByName("rodopi-large-1");
        assertNotNull(model);
        assertEquals(ModelSize.LARGE, model.getSize());
    }

    @Test
    void testWhenAllSmallModelsAreFreeReturnsTheFirstOneInTheSystem(){

        var maritsaSmallOne =
            modelRepository.findFreeBySize(ModelSize.SMALL);

        assertEquals("maritsa-small-1", maritsaSmallOne.getName());
        assertEquals(ModelSize.SMALL, maritsaSmallOne.getSize());
    }

    @Test
    void testThatSecondModelIsReturnedWhenFirstOneIsBusy(){
        AiModel maritsaSmallOne =
            modelRepository.findByName("maritsa-small-1");
        maritsaSmallOne.setBusy(true);

        var maritsaSmallTwo =
                modelRepository.findFreeBySize(ModelSize.SMALL);

        assertNotEquals("maritsa-small-1", maritsaSmallTwo.getName());
        assertEquals("maritsa-small-2", maritsaSmallTwo.getName());
    }

    @Test
    @DisplayName("Няма свободен малък модел")
    void returnsNullWhenBothSmallModelsAreBusy() {
        AiModel firstSmallModel = modelRepository.findByName("maritsa-small-1");
        AiModel secondSmallModel = modelRepository.findByName("maritsa-small-2");
        firstSmallModel.setBusy(true);
        secondSmallModel.setBusy(true);

        AiModel freeModel = modelRepository.findFreeBySize(ModelSize.SMALL);

        assertNull(freeModel);
    }
}
