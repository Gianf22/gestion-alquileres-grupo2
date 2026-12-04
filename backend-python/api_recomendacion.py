import joblib
import pandas as pd
from fastapi import FastAPI
from pydantic import BaseModel

app = FastAPI(title="API Recomendacion de Unidades")
from pathlib import Path
@app.get("/")
def root():
    return {"status": "ok", "service": "api_recomendacion"}
    
BASE_DIR = Path(__file__).resolve().parent

RUTA_MODELO = BASE_DIR / "modelo_recomendacion_unidades.joblib"

modelo = joblib.load(RUTA_MODELO)


class InquilinoInput(BaseModel):
    sueldo: float
    edad: int


class UnidadInput(BaseModel):
    idUnidad: str
    precioRenta: float
    piso: int
    numeroUnidad: int
    distrito: str
    numeroPisos: int
    unidadesPorPiso: int


class RecomendacionRequest(BaseModel):
    inquilino: InquilinoInput
    unidades: list[UnidadInput]


class UnidadRecomendadaOutput(BaseModel):
    idUnidad: str
    scoreAfinidad: float
    cumpleSolvencia2x: bool
    motivo: str


@app.post("/recomendar", response_model=list[UnidadRecomendadaOutput])
def recomendar_unidades(req: RecomendacionRequest):
    if not req.unidades:
        return []

    filas = []
    for u in req.unidades:
        cumple_2x = 1 if req.inquilino.sueldo >= (2.0 * u.precioRenta) else 0
        ratio = req.inquilino.sueldo / max(u.precioRenta, 1.0)
        pct_renta = (u.precioRenta / max(req.inquilino.sueldo, 1.0)) * 100.0
        piso_norm = u.piso / max(u.numeroPisos, 1)
        densidad = u.numeroPisos * u.unidadesPorPiso

        filas.append({
            "sueldo": req.inquilino.sueldo,
            "edad": req.inquilino.edad,
            "numero_pisos": u.numeroPisos,
            "unidades_por_piso": u.unidadesPorPiso,
            "piso": u.piso,
            "numero_unidad": u.numeroUnidad,
            "precio_renta": u.precioRenta,
            "ratio_solvencia": ratio,
            "cumple_solvencia_2x": cumple_2x,
            "porcentaje_ingreso_renta": pct_renta,
            "piso_normalizado": piso_norm,
            "densidad_edificio": densidad,
            "distrito": u.distrito.strip(),
        })

    df_pred = pd.DataFrame(filas)
    scores = modelo.predict(df_pred)

    resultados = []
    for u, fila, score in zip(req.unidades, filas, scores):
        score_limpio = round(float(max(0.0, min(100.0, score))), 2)
        cumple = bool(fila["cumple_solvencia_2x"])
        pct_ingreso = fila["porcentaje_ingreso_renta"]
        if score_limpio >= 75.0:
            motivo = f"Alta afinidad en {u.distrito.strip()} · {pct_ingreso:.0f}% del ingreso"
        elif score_limpio >= 50.0:
            motivo = f"Afinidad moderada en {u.distrito.strip()} · {pct_ingreso:.0f}% del ingreso"
        else:
            motivo = f"Baja afinidad para {u.distrito.strip()} · {pct_ingreso:.0f}% del ingreso"

        resultados.append(
            UnidadRecomendadaOutput(
                idUnidad=u.idUnidad,
                scoreAfinidad=score_limpio,
                cumpleSolvencia2x=cumple,
                motivo=motivo,
            )
        )

    resultados.sort(key=lambda item: item.scoreAfinidad, reverse=True)
    return resultados
