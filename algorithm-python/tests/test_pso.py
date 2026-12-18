import unittest
from experiments.pso import run, normalize

class PsoTest(unittest.TestCase):
    def test_seed_and_split_are_reproducible(self):
        first, second = run(42), run(42)
        self.assertEqual(first, second)
        self.assertFalse(set(first["trainingQueries"]) & set(first["validationQueries"]))
        self.assertFalse(set(first["validationQueries"]) & set(first["testQueries"]))
        self.assertAlmostEqual(sum(first["pso"]["weights"].values()), 1)
        self.assertTrue(all(v > 0 for v in first["pso"]["weights"].values()))
        self.assertIn("synthetic",first["dataset"])
        self.assertEqual(len(first["trainingQueries"]) + len(first["validationQueries"]) + len(first["testQueries"]), 48)
        self.assertFalse(first["onlineWeightsChanged"])

    def test_normalization_handles_negative_particles(self):
        vector=normalize([-3,0,1,2])
        self.assertAlmostEqual(sum(vector),1)
        self.assertTrue(all(v>0 for v in vector))

if __name__=="__main__":
    unittest.main()

