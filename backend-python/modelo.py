import joblib
import numpy as np
import pandas as pd
from sklearn.compose import ColumnTransformer
from sklearn.ensemble import RandomForestRegressor
from sklearn.linear_model import Ridge
from sklearn.metrics import mean_absolute_error, mean_squared_error, r2_score
from sklearn.model_selection import train_test_split
from sklearn.pipeline import Pipeline
from sklearn.preprocessing import OneHotEncoder, StandardScaler

DISTRITOS_LIMA = [
    "Ancón", "Ate", "Barranco", "Breña", "Carabayllo", "Cercado de Lima", "Chaclacayo",
    "Chorrillos", "Cieneguilla", "Comas", "El Agustino", "Independencia", "Jesús María",
    "La Molina", "La Victoria", "Lince", "Los Olivos", "Lurigancho", "Lurín",
    "Magdalena del Mar", "Miraflores", "Pachacámac", "Pucusana", "Pueblo Libre",
    "Puente Piedra", "Punta Hermosa", "Punta Negra", "Rímac", "San Bartolo", "San Borja",
    "San Isidro", "San Juan de Lurigancho", "San Juan de Miraflores", "San Luis",
    "San Martín de Porres", "San Miguel", "Santa Anita", "Santa María del Mar", "Santa Rosa",
    "Santiago de Surco", "Surquillo", "Villa El Salvador", "Villa María del Triunfo",
]


# 1. Generar dataset sintético coherente con las reglas del sistema
def generar_dataset_sintetico(n_muestras: int = 1500, seed: int = 42) -> list[dict]:
    rng = np.random.default_rng(seed)
    registros = []

    for _ in range(n_muestras):
        sueldo = float(np.round(rng.uniform(1500.0, 12000.0), 2))
        edad = int(rng.integers(20, 70))
        distrito = str(rng.choice(DISTRITOS_LIMA))
        numero_pisos = int(rng.integers(1, 12))
        unidades_por_piso = int(rng.integers(1, 6))
        piso = int(rng.integers(1, numero_pisos + 1))
        numero_unidad = int(rng.integers(1, unidades_por_piso + 1))
        precio_renta = float(np.round(rng.uniform(700.0, 4500.0), 2))

        # Regla de negocio: solvencia mínima 2x (sueldo >= 2 * renta)
        ratio_solvencia = sueldo / max(precio_renta, 1.0)
        cumple_2x = 1 if sueldo >= (2.0 * precio_renta) else 0
        porcentaje_renta = (precio_renta / max(sueldo, 1.0)) * 100.0
        piso_normalizado = piso / max(numero_pisos, 1)
        densidad_edificio = numero_pisos * unidades_por_piso

        if not cumple_2x:
            score = float(np.clip(rng.normal(15.0, 8.0), 0.0, 35.0))
        else:
            # Ideal: ratio entre ~2.2 y 3.5 (renta ~28% a 45% del sueldo)
            ajuste_ratio = max(0.0, 1.0 - abs(ratio_solvencia - 2.8) / 3.0)
            bonus_piso_bajo = 6.0 if (edad >= 55 and piso <= 2) else 0.0
            score = 55.0 + (35.0 * ajuste_ratio) + bonus_piso_bajo + float(rng.normal(0.0, 4.0))
            score = float(np.clip(score, 40.0, 100.0))

        registros.append({
            "sueldo": sueldo,
            "edad": edad,
            "distrito": distrito,
            "numero_pisos": numero_pisos,
            "unidades_por_piso": unidades_por_piso,
            "piso": piso,
            "numero_unidad": numero_unidad,
            "precio_renta": precio_renta,
            "ratio_solvencia": round(ratio_solvencia, 4),
            "cumple_solvencia_2x": cumple_2x,
            "porcentaje_ingreso_renta": round(porcentaje_renta, 2),
            "piso_normalizado": round(piso_normalizado, 4),
            "densidad_edificio": densidad_edificio,
            "score_afinidad": round(score, 2),
        })

    return registros


# 2. Extraer a estructura de trabajo (lista -> DataFrame)
lista_datos = generar_dataset_sintetico(n_muestras=1500)
df = pd.DataFrame(lista_datos)


# 3 y 4. Limpieza, preprocesamiento e ingeniería de características
def preparar_features(data: pd.DataFrame) -> pd.DataFrame:
    limpio = data.copy()
    limpio = limpio[
        (limpio["sueldo"] > 0) &
        (limpio["precio_renta"] > 0) &
        (limpio["edad"] >= 18) &
        (limpio["numero_pisos"] >= 1) &
        (limpio["unidades_por_piso"] >= 1)
    ].copy()

    limpio["distrito"] = limpio["distrito"].astype(str).str.strip()
    limpio["ratio_solvencia"] = limpio["sueldo"] / limpio["precio_renta"].clip(lower=1.0)
    limpio["cumple_solvencia_2x"] = (limpio["sueldo"] >= 2.0 * limpio["precio_renta"]).astype(int)
    limpio["porcentaje_ingreso_renta"] = (limpio["precio_renta"] / limpio["sueldo"].clip(lower=1.0)) * 100.0
    limpio["piso_normalizado"] = limpio["piso"] / limpio["numero_pisos"].clip(lower=1)
    limpio["densidad_edificio"] = limpio["numero_pisos"] * limpio["unidades_por_piso"]
    return limpio


df_prep = preparar_features(df)

columnas_numericas = [
    "sueldo",
    "edad",
    "numero_pisos",
    "unidades_por_piso",
    "piso",
    "numero_unidad",
    "precio_renta",
    "ratio_solvencia",
    "cumple_solvencia_2x",
    "porcentaje_ingreso_renta",
    "piso_normalizado",
    "densidad_edificio",
]
columnas_categoricas = ["distrito"]
target = "score_afinidad"

X = df_prep[columnas_numericas + columnas_categoricas]
y = df_prep[target]

# 5. División train / test
X_train, X_test, y_train, y_test = train_test_split(
    X, y, test_size=0.2, random_state=42
)

preprocesador = ColumnTransformer(
    transformers=[
        ("num", StandardScaler(), columnas_numericas),
        ("cat", OneHotEncoder(handle_unknown="ignore"), columnas_categoricas),
    ]
)

# 6. Entrenamiento y evaluación de rendimiento (Regresión lineal/Ridge vs RandomForest)
modelos = {
    "Ridge (Regresion Lineal Regularizada)": Ridge(alpha=1.0),
    "RandomForestRegressor": RandomForestRegressor(n_estimators=150, random_state=42),
}

mejor_nombre = None
mejor_pipeline = None
mejor_mae = float("inf")

for nombre, estimador in modelos.items():
    pipe = Pipeline(steps=[("prep", preprocesador), ("modelo", estimador)])
    pipe.fit(X_train, y_train)
    pred = pipe.predict(X_test)

    mae = mean_absolute_error(y_test, pred)
    rmse = np.sqrt(mean_squared_error(y_test, pred))
    r2 = r2_score(y_test, pred)

    print(f"=== {nombre} ===")
    print(f"MAE:  {mae:.2f}")
    print(f"RMSE: {rmse:.2f}")
    print(f"R2:   {r2:.4f}\n")

    if mae < mejor_mae:
        mejor_mae = mae
        mejor_nombre = nombre
        mejor_pipeline = pipe

# 7. Guardar el mejor modelo para consumirlo desde la API
joblib.dump(mejor_pipeline, "modelo_recomendacion_unidades.joblib")
print(f"Modelo guardado: {mejor_nombre} (MAE={mejor_mae:.2f})")